package com.edusistem.core.exam.application.use_case.service;

import com.edusistem.core.audit.domain.enums.AuditAction;
import com.edusistem.core.audit.domain.inputports.RecordAuditUseCase;
import com.edusistem.core.audit.domain.vo.AuditTarget;
import com.edusistem.core.exam.application.use_case.service.ExamContextLoader.ExamContext;
import com.edusistem.core.exam.domain.entity.ExamVersion;
import com.edusistem.core.exam.domain.inputports.GenerateAnswerSheetUseCase;
import com.edusistem.core.exam.domain.outputports.AnswerSheetRendererPort;
import com.edusistem.core.exam.domain.vo.AnswerSheetData;
import com.edusistem.core.exam.domain.vo.AnswerSheetLayout;
import com.edusistem.core.exam.domain.vo.PdfDocument;
import com.edusistem.core.exam.domain.vo.QrPayload;
import com.edusistem.core.exam.domain.vo.QuestionBookletData;
import com.edusistem.core.shared.domain.exceptions.BusinessRuleException;
import com.edusistem.core.shared.domain.exceptions.ResourceNotFoundException;
import com.edusistem.core.student.domain.entity.Student;
import com.edusistem.core.student.domain.outputports.StudentGroupRepositoryPort;
import com.edusistem.core.student.domain.outputports.StudentRepositoryPort;
import java.util.List;

public class AnswerSheetService implements GenerateAnswerSheetUseCase {

    private final ExamContextLoader loader;
    private final StudentRepositoryPort students;
    private final StudentGroupRepositoryPort studentGroups;
    private final AnswerSheetRendererPort renderer;
    private final RecordAuditUseCase audit;

    public AnswerSheetService(ExamContextLoader loader, StudentRepositoryPort students,
                              StudentGroupRepositoryPort studentGroups, AnswerSheetRendererPort renderer,
                              RecordAuditUseCase audit) {
        this.loader = loader;
        this.students = students;
        this.studentGroups = studentGroups;
        this.renderer = renderer;
        this.audit = audit;
    }

    @Override
    public PdfDocument forStudent(Long teacherId, Long examId, Long studentId, boolean includeQuestions) {
        ExamContext ctx = readyContext(teacherId, examId);
        Student student = students.findById(studentId).orElseThrow(() -> ResourceNotFoundException.of("Student", studentId));
        if (!studentGroups.existsActive(studentId, ctx.period().groupId())) {
            throw ResourceNotFoundException.of("Student", studentId);
        }
        List<ExamVersion> versions = loader.versions(examId);
        ExamVersion version = null;
        if (!versions.isEmpty()) {
            List<Student> roster = students.findActiveByGroupId(ctx.period().groupId());
            int index = 0;
            for (int i = 0; i < roster.size(); i++) {
                if (roster.get(i).getId().equals(studentId)) {
                    index = i;
                }
            }
            version = versions.get(index % versions.size());
        }
        byte[] pdf = renderer.render(List.of(sheetFor(ctx, student, version, includeQuestions)));
        audit.success(teacherId, AuditAction.EXPORT, target("AnswerSheet", examId, ctx,
                AuditTarget.label(ctx.evaluation().getName(), student.getFirstName() + " " + student.getLastName())),
                "student " + student.getStudentCode());
        return new PdfDocument("answer-sheet-exam" + examId + "-" + student.getStudentCode() + ".pdf", pdf);
    }

    @Override
    public PdfDocument forGroup(Long teacherId, Long examId, boolean includeQuestions) {
        ExamContext ctx = readyContext(teacherId, examId);
        List<Student> groupStudents = students.findActiveByGroupId(ctx.period().groupId());
        if (groupStudents.isEmpty()) {
            throw new BusinessRuleException("GROUP_HAS_NO_STUDENTS", "The group has no active students");
        }
        // con versiones se alternan en el orden de la lista (A, B, C, A...), así los vecinos de pupitre difieren
        List<ExamVersion> versions = loader.versions(examId);
        List<AnswerSheetData> sheets = new java.util.ArrayList<>();
        for (int i = 0; i < groupStudents.size(); i++) {
            sheets.add(sheetFor(ctx, groupStudents.get(i),
                    versions.isEmpty() ? null : versions.get(i % versions.size()), includeQuestions));
        }
        byte[] pdf = renderer.render(sheets);
        audit.success(teacherId, AuditAction.EXPORT, target("AnswerSheet", examId, ctx, ctx.evaluation().getName()),
                groupStudents.size() + " sheets");
        return new PdfDocument("answer-sheets-exam" + examId + ".pdf", pdf);
    }

    @Override
    public PdfDocument questionBooklet(Long teacherId, Long examId, String versionCode) {
        ExamContext ctx = readyContext(teacherId, examId);
        ExamVersion version = null;
        if (versionCode != null && !versionCode.isBlank()) {
            String code = versionCode.trim().toUpperCase(java.util.Locale.ROOT);
            version = loader.versions(examId).stream().filter(v -> v.getCode().equals(code)).findFirst()
                    .orElseThrow(() -> new ResourceNotFoundException("EXAM_VERSION_NOT_FOUND",
                            "The exam has no version " + code));
        }
        byte[] pdf = renderer.renderBooklet(bookletFor(ctx, version));
        audit.success(teacherId, AuditAction.EXPORT, target("QuestionBooklet", examId, ctx, ctx.evaluation().getName()),
                ctx.evaluation().getName() + (version == null ? "" : " (version " + version.getCode() + ")"));
        return new PdfDocument("questions-exam" + examId + (version == null ? "" : "-" + version.getCode()) + ".pdf",
                pdf);
    }

    private static AuditTarget target(String entityType, Long examId, ExamContext ctx, String label) {
        return AuditTarget.inTeachingPeriod(entityType, examId, ctx.evaluation().getTeachingPeriodId(), label);
    }

    private ExamContext readyContext(Long teacherId, Long examId) {
        ExamContext ctx = loader.load(teacherId, examId);
        if (!ctx.exam().isReady()) {
            throw new BusinessRuleException("EXAM_NOT_READY", "Define all the exam questions before generating answer sheets");
        }
        return ctx;
    }

    /** Con versiones, el nombre impreso lleva la versión: "Parcial 1 · Versión B". */
    private static String examName(ExamContext ctx, ExamVersion version) {
        return ctx.evaluation().getName() + (version == null ? "" : " · Versión " + version.getCode());
    }

    private static QuestionBookletData bookletFor(ExamContext ctx, ExamVersion version) {
        var period = ctx.period();
        return new QuestionBookletData(examName(ctx, version), period.subjectName(),
                period.gradeName() + " " + period.groupName(),
                version == null ? ctx.exam().getQuestions() : version.printedQuestions(ctx.exam()));
    }

    private AnswerSheetData sheetFor(ExamContext ctx, Student student, ExamVersion version, boolean includeQuestions) {
        var period = ctx.period();
        return new AnswerSheetData(examName(ctx, version), period.subjectName(),
                period.gradeName() + " " + period.groupName(), student.getLastName() + " " + student.getFirstName(),
                student.getStudentCode(), QrPayload.encode(ctx.exam().getId(), student.getStudentCode(),
                version == null ? null : version.getCode()),
                new AnswerSheetLayout(ctx.exam().getNumberOfQuestions(), ctx.exam().optionCount()),
                includeQuestions ? bookletFor(ctx, version) : null);
    }
}
