package com.edusistem.core.exam.application.use_case.service;

import com.edusistem.core.audit.domain.enums.AuditAction;
import com.edusistem.core.audit.domain.inputports.RecordAuditUseCase;
import com.edusistem.core.audit.domain.vo.AuditTarget;
import com.edusistem.core.exam.application.use_case.dtos.SubmissionCommands;
import com.edusistem.core.exam.application.use_case.service.ExamContextLoader.ExamContext;
import com.edusistem.core.exam.domain.entity.Exam;
import com.edusistem.core.exam.domain.entity.ExamAnswer;
import com.edusistem.core.exam.domain.entity.ExamQuestion;
import com.edusistem.core.exam.domain.entity.ExamSubmission;
import com.edusistem.core.exam.domain.entity.ExamVersion;
import com.edusistem.core.exam.domain.enums.ExamSubmissionStatus;
import com.edusistem.core.exam.domain.exceptions.AnswerSheetProcessingException;
import com.edusistem.core.exam.domain.inputports.SubmitAnswerSheetUseCase;
import com.edusistem.core.exam.domain.outputports.AnswerSheetProcessorPort;
import com.edusistem.core.exam.domain.outputports.ExamSubmissionRepositoryPort;
import com.edusistem.core.exam.domain.service.BubbleClassifier;
import com.edusistem.core.exam.domain.service.ExamScorer;
import com.edusistem.core.exam.domain.vo.AnswerSheetLayout;
import com.edusistem.core.exam.domain.vo.BubbleReading;
import com.edusistem.core.exam.domain.vo.DetectedAnswer;
import com.edusistem.core.exam.domain.vo.ImageFormat;
import com.edusistem.core.exam.domain.vo.QrPayload;
import com.edusistem.core.exam.domain.vo.SheetScan;
import com.edusistem.core.exam.domain.vo.SubmissionDetails;
import com.edusistem.core.grading.domain.entity.GradingScale;
import com.edusistem.core.shared.application.transaction.UseCaseTransactional;
import com.edusistem.core.shared.domain.exceptions.BusinessRuleException;
import com.edusistem.core.shared.domain.exceptions.ConflictException;
import com.edusistem.core.shared.domain.exceptions.DomainException;
import com.edusistem.core.shared.domain.exceptions.InvalidRequestException;
import com.edusistem.core.shared.domain.exceptions.ResourceNotFoundException;
import com.edusistem.core.shared.domain.outputports.FileStoragePort;
import com.edusistem.core.student.domain.entity.Student;
import com.edusistem.core.student.domain.outputports.StudentGroupRepositoryPort;
import com.edusistem.core.student.domain.outputports.StudentRepositoryPort;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Procesa la foto de una hoja. Toda la operación (submission + respuestas + resultado) es una única transacción.
 * Los fallos de lectura de imagen NO propagan excepción: la submission queda FAILED con su motivo, para consulta.
 * Los fallos de identificación (QR ilegible/inválido, examen o estudiante incorrectos) sí se rechazan sin persistir.
 */
public class SubmissionProcessingService implements SubmitAnswerSheetUseCase {

    private static final Logger log = LoggerFactory.getLogger(SubmissionProcessingService.class);

    private final ExamContextLoader loader;
    private final AnswerSheetProcessorPort processor;
    private final ExamSubmissionRepositoryPort submissions;
    private final StudentRepositoryPort students;
    private final StudentGroupRepositoryPort studentGroups;
    private final FileStoragePort storage;
    private final BubbleClassifier classifier;
    private final SubmissionDetailsAssembler assembler;
    private final RecordAuditUseCase audit;
    private final Clock clock;

    public SubmissionProcessingService(ExamContextLoader loader, AnswerSheetProcessorPort processor,
                                       ExamSubmissionRepositoryPort submissions, StudentRepositoryPort students,
                                       StudentGroupRepositoryPort studentGroups, FileStoragePort storage,
                                       BubbleClassifier classifier, SubmissionDetailsAssembler assembler,
                                       RecordAuditUseCase audit, Clock clock) {
        this.loader = loader;
        this.processor = processor;
        this.submissions = submissions;
        this.students = students;
        this.studentGroups = studentGroups;
        this.storage = storage;
        this.classifier = classifier;
        this.assembler = assembler;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    @UseCaseTransactional
    public SubmissionDetails submit(SubmissionCommands.Submit command) {
        ExamContext ctx = loader.load(command.teacherId(), command.examId());
        Exam exam = ctx.exam();
        String qrText = null;
        Student student;
        SheetScan scan;
        ExamVersion version;
        try {
            requireImage(command.image());
            if (!exam.isReady()) {
                throw new BusinessRuleException("EXAM_NOT_READY", "The exam questions are not fully defined");
            }
            loader.requireScale(ctx.evaluation().getTeachingPeriodId());
            // una sola decodificación para QR y burbujas; el lote ya trae el análisis de la página
            scan = command.scan() != null ? command.scan()
                    : processor.scan(command.image(), new AnswerSheetLayout(exam.getNumberOfQuestions(), exam.optionCount()));
            qrText = scan.qrText();
            QrPayload payload = qrText == null ? null : QrPayload.parse(qrText);
            student = identifyStudent(command, ctx, payload);
            version = resolveVersion(command, exam, payload);
        } catch (DomainException e) {
            audit.failure(command.teacherId(), AuditAction.EXAM_PROCESSED, ExamService.target(command.examId(), ctx.evaluation()),
                    e.getCode() + ": " + e.getMessage());
            throw e;
        }

        Optional<ExamSubmission> existing = submissions.findByExamIdAndStudentId(exam.getId(), student.getId());
        if (existing.isPresent() && !command.replace() && (existing.get().getStatus() == ExamSubmissionStatus.PROCESSED
                || existing.get().getStatus() == ExamSubmissionStatus.REVIEW_REQUIRED)) {
            audit.failure(command.teacherId(), AuditAction.EXAM_PROCESSED, ExamService.target(command.examId(), ctx.evaluation()),
                    "SUBMISSION_ALREADY_EXISTS for student " + student.getStudentCode());
            throw new ConflictException("SUBMISSION_ALREADY_EXISTS",
                    "This student already has a processed submission; use replace=true to process it again");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        ExamSubmission submission = existing.orElseGet(() -> ExamSubmission.builder().examId(exam.getId())
                .studentId(student.getId()).build());
        submission.setStudentCode(student.getStudentCode());
        submission.setDetectedQrData(qrText);
        String previousImagePath = submission.getImagePath();
        submission.setImagePath(storage.store("submissions/exam-" + exam.getId(), command.fileName(), command.image()));
        submission.setSubmittedAt(now);
        submission.setStatus(ExamSubmissionStatus.PROCESSING);
        submission.setVersionCode(version == null ? null : version.getCode());

        try {
            GradingScale scale = loader.requireScale(ctx.evaluation().getTeachingPeriodId());
            BubbleReading reading = scan.requireReading();
            applyReading(submission, exam, version, scale, ctx.evaluation().getMaximumScore(),
                    classifier.classify(reading), now);
        } catch (AnswerSheetProcessingException e) {
            submission.markFailed(e.getMessage(), now);
        } catch (RuntimeException e) {
            log.error("Unexpected error processing answer sheet for exam {}", exam.getId(), e);
            submission.markFailed("Unexpected error while processing the image", now);
        }

        ExamSubmission saved = submissions.save(submission);
        deletePreviousImage(previousImagePath, saved.getImagePath());
        AuditTarget target = SubmissionReviewService.target(saved, ctx, student);
        if (saved.getStatus() == ExamSubmissionStatus.FAILED) {
            audit.failure(command.teacherId(), AuditAction.EXAM_PROCESSED, target, saved.getStatusDetail());
        } else {
            audit.success(command.teacherId(), AuditAction.EXAM_PROCESSED, target,
                    "status " + saved.getStatus() + ", score " + saved.getScore() + ", finalGrade " + saved.getFinalGrade());
        }
        return assembler.assemble(saved);
    }

    /**
     * Al reemplazar una hoja, la foto anterior (datos del estudiante) no debe quedar huérfana en disco. Se borra al
     * confirmar: si la transacción se revierte, la submission sigue apuntando a ella.
     */
    private void deletePreviousImage(String previousPath, String currentPath) {
        if (previousPath != null && !previousPath.equals(currentPath)) {
            storage.deleteAfterCommit(previousPath);
        }
    }

    /**
     * Guarda las respuestas en la numeración y letras originales: con versiones, la burbuja de la posición impresa p y
     * letra L se traduce a la pregunta y opción originales que esa versión imprimió ahí.
     */
    private void applyReading(ExamSubmission submission, Exam exam, ExamVersion version, GradingScale scale,
                              BigDecimal maximumScore, List<DetectedAnswer> detected, LocalDateTime now) {
        if (detected.size() != exam.getNumberOfQuestions()) {
            throw new AnswerSheetProcessingException("SHEET_READ_ERROR", "The sheet reading does not match the exam");
        }
        List<ExamAnswer> answers = new ArrayList<>();
        for (DetectedAnswer d : detected) {
            int number = version == null ? d.questionNumber() : version.originalQuestion(d.questionNumber());
            String option = version == null ? d.selectedOption()
                    : version.originalLetter(d.questionNumber(), d.selectedOption());
            ExamQuestion question = exam.questionByNumber(number);
            answers.add(ExamAnswer.builder().questionId(question.getId()).selectedOption(option)
                    .detectionStatus(d.status()).detectionConfidence(d.confidence()).build());
        }
        submission.setAnswers(answers);
        // hoja nueva: una nota fijada a mano sobre la hoja anterior ya no aplica
        submission.setScoreOverride(null);
        submission.applyScore(ExamScorer.score(exam.getQuestions(), answers), scale, maximumScore);
        submission.setProcessedAt(now);
        submission.refreshReviewStatus();
    }

    /**
     * Versión que presentó el estudiante: la del QR (EDU2) o, sin QR, la indicada a mano. Una hoja EDU1 de un examen que
     * después recibió versiones corresponde a la A, que conserva el orden original.
     */
    private ExamVersion resolveVersion(SubmissionCommands.Submit command, Exam exam, QrPayload payload) {
        List<ExamVersion> versions = loader.versions(exam.getId());
        String code = payload != null ? payload.versionCode()
                : command.versionCode() == null || command.versionCode().isBlank() ? null
                : command.versionCode().trim().toUpperCase(java.util.Locale.ROOT);
        if (versions.isEmpty()) {
            if (code != null && !"A".equals(code)) {
                throw new BusinessRuleException("QR_VERSION_UNKNOWN", "The exam has no version " + code);
            }
            return null;
        }
        if (code == null) {
            if (payload != null) {
                code = "A";
            } else {
                throw new BusinessRuleException("VERSION_REQUIRED",
                        "This exam has versions; provide versionCode to assign the sheet manually");
            }
        }
        String wanted = code;
        return versions.stream().filter(v -> v.getCode().equals(wanted)).findFirst()
                .orElseThrow(() -> new BusinessRuleException("QR_VERSION_UNKNOWN", "The exam has no version " + wanted));
    }

    private Student identifyStudent(SubmissionCommands.Submit command, ExamContext ctx, QrPayload payload) {
        Student student;
        if (payload != null) {
            if (payload.examId() != ctx.exam().getId()) {
                throw new BusinessRuleException("QR_EXAM_MISMATCH", "The QR code belongs to a different exam");
            }
            student = students.findByTeacherIdAndStudentCode(command.teacherId(), payload.studentCode()).orElseThrow(
                    () -> new BusinessRuleException("QR_STUDENT_NOT_FOUND", "The QR code refers to an unknown student"));
            if (command.studentId() != null && !command.studentId().equals(student.getId())) {
                throw new BusinessRuleException("STUDENT_MISMATCH", "The QR code belongs to a different student");
            }
        } else if (command.studentId() != null) {
            student = students.findById(command.studentId())
                    .orElseThrow(() -> ResourceNotFoundException.of("Student", command.studentId()));
        } else {
            throw new BusinessRuleException("QR_NOT_DETECTED",
                    "No QR code was detected; retake the photo or provide studentId to assign the sheet manually");
        }
        if (!studentGroups.existsActive(student.getId(), ctx.period().groupId())) {
            throw new BusinessRuleException("STUDENT_NOT_IN_GROUP",
                    "The student does not belong to the group of this exam's teaching period");
        }
        return student;
    }

    private static void requireImage(byte[] image) {
        if (ImageFormat.detect(image).isEmpty()) {
            throw new InvalidRequestException("INVALID_IMAGE", "Only non-empty JPEG or PNG images are supported");
        }
    }
}
