package com.edusistem.core.gradebook.application.use_case.service;

import com.edusistem.core.academic.domain.outputports.TeachingPeriodRepositoryPort;
import com.edusistem.core.academic.domain.vo.TeachingPeriodView;
import com.edusistem.core.audit.domain.enums.AuditAction;
import com.edusistem.core.audit.domain.inputports.RecordAuditUseCase;
import com.edusistem.core.audit.domain.vo.AuditTarget;
import com.edusistem.core.evaluation.domain.enums.EvaluationCategoryCode;
import com.edusistem.core.gradebook.domain.inputports.GenerateReportCardUseCase;
import com.edusistem.core.gradebook.domain.inputports.QueryGradebookUseCase;
import com.edusistem.core.gradebook.domain.outputports.ReportCardRendererPort;
import com.edusistem.core.gradebook.domain.vo.EvaluationType;
import com.edusistem.core.gradebook.domain.vo.GradebookEntry;
import com.edusistem.core.gradebook.domain.vo.GradebookRow;
import com.edusistem.core.gradebook.domain.vo.ReportCardData;
import com.edusistem.core.gradebook.domain.vo.StoredFile;
import com.edusistem.core.gradebook.domain.vo.StudentGradeReport;
import com.edusistem.core.shared.application.service.OwnershipGuard;
import com.edusistem.core.shared.domain.exceptions.BusinessRuleException;
import com.edusistem.core.student.domain.entity.Student;
import com.edusistem.core.student.domain.outputports.StudentRepositoryPort;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;

/** Boletín del periodo en PDF, a partir del mismo reporte que muestra la app (las notas siempre coinciden). */
public class ReportCardService implements GenerateReportCardUseCase {

    private static final String PDF = "application/pdf";

    private final QueryGradebookUseCase gradebook;
    private final TeachingPeriodRepositoryPort teachingPeriods;
    private final StudentRepositoryPort students;
    private final ReportCardRendererPort renderer;
    private final OwnershipGuard guard;
    private final RecordAuditUseCase audit;
    private final Clock clock;
    private final ZoneId schoolZone;

    public ReportCardService(QueryGradebookUseCase gradebook, TeachingPeriodRepositoryPort teachingPeriods,
                             StudentRepositoryPort students, ReportCardRendererPort renderer, OwnershipGuard guard,
                             RecordAuditUseCase audit, Clock clock, ZoneId schoolZone) {
        this.gradebook = gradebook;
        this.teachingPeriods = teachingPeriods;
        this.students = students;
        this.renderer = renderer;
        this.guard = guard;
        this.audit = audit;
        this.clock = clock;
        this.schoolZone = schoolZone;
    }

    @Override
    public StoredFile forStudent(Long teacherId, Long teachingPeriodId, Long studentId) {
        StudentGradeReport report = gradebook.studentReport(teacherId, teachingPeriodId, studentId);
        TeachingPeriodView period = teachingPeriods.findViewById(teachingPeriodId).orElseThrow();
        byte[] pdf = renderer.render(List.of(card(period, report)));
        audit.success(teacherId, AuditAction.EXPORT, AuditTarget.inTeachingPeriod("ReportCard", studentId,
                teachingPeriodId, AuditTarget.label("Boletín", report.student().fullName())), "student report card");
        return new StoredFile("boletin-" + slug(period.label()) + "-" + report.student().getStudentCode() + ".pdf", PDF,
                pdf);
    }

    @Override
    public StoredFile forGroup(Long teacherId, Long teachingPeriodId) {
        guard.requireTeachingPeriod(teacherId, teachingPeriodId);
        TeachingPeriodView period = teachingPeriods.findViewById(teachingPeriodId).orElseThrow();
        List<Student> group = students.findActiveByGroupId(period.groupId());
        if (group.isEmpty()) {
            throw new BusinessRuleException("GROUP_HAS_NO_STUDENTS", "The group has no active students");
        }
        List<ReportCardData> cards = group.stream()
                .map(s -> card(period, gradebook.studentReport(teacherId, teachingPeriodId, s.getId()))).toList();
        byte[] pdf = renderer.render(cards);
        audit.success(teacherId, AuditAction.EXPORT, AuditTarget.inTeachingPeriod("ReportCard", teachingPeriodId,
                teachingPeriodId, "Boletines " + period.label()), cards.size() + " report cards");
        return new StoredFile("boletines-" + slug(period.label()) + ".pdf", PDF, pdf);
    }

    private ReportCardData card(TeachingPeriodView period, StudentGradeReport report) {
        List<ReportCardData.Category> categories = report.categories().stream()
                .map(c -> new ReportCardData.Category(EvaluationCategoryCode.labelOf(c.categoryName()), c.weight(), c.gradeOnScale())).toList();
        int present = 0;
        int absent = 0;
        int notCounted = 0;
        int sessions = 0;
        List<ReportCardData.Evaluation> evaluations = new java.util.ArrayList<>();
        for (GradebookEntry e : report.evaluations()) {
            GradebookRow r = e.row();
            if (r.type() == EvaluationType.ATTENDANCE) {
                sessions++;
                if (r.excluded() || r.earned() == null) {
                    notCounted++;
                } else if (r.earned().signum() > 0) {
                    present++;
                } else {
                    absent++;
                }
                continue;
            }
            evaluations.add(new ReportCardData.Evaluation(r.evaluationDate(), r.name(),
                    EvaluationCategoryCode.labelOf(e.categoryName()), r.earned(),
                    r.maximumScore(), r.comment(), r.pending()));
        }
        String scale = report.scale() == null ? null
                : report.scale().getMinimumValue().stripTrailingZeros().toPlainString() + " a "
                + report.scale().getMaximumValue().stripTrailingZeros().toPlainString();
        return new ReportCardData(period.subjectName(), period.gradeName() + " " + period.groupName(),
                period.academicPeriodName(), period.startDate(), period.endDate(), report.student().fullName(),
                report.student().getStudentCode(), scale, report.passingGrade(), report.periodGrade(),
                report.passing(), categories, evaluations, new ReportCardData.Attendance(sessions, present, absent,
                notCounted), report.observation() == null ? null : report.observation().getText(),
                LocalDateTime.now(clock.withZone(schoolZone)));
    }

    private static String slug(String value) {
        String normalized = java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-");
        return normalized.replaceAll("(^-|-$)", "");
    }
}
