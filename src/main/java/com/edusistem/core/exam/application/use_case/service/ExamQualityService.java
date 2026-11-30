package com.edusistem.core.exam.application.use_case.service;

import com.edusistem.core.audit.domain.enums.AuditAction;
import com.edusistem.core.audit.domain.inputports.RecordAuditUseCase;
import com.edusistem.core.exam.application.use_case.dtos.ExamCommands;
import com.edusistem.core.exam.application.use_case.service.ExamContextLoader.ExamContext;
import com.edusistem.core.exam.domain.entity.Exam;
import com.edusistem.core.exam.domain.entity.ExamQuestion;
import com.edusistem.core.exam.domain.entity.ExamSubmission;
import com.edusistem.core.exam.domain.entity.ExamVersion;
import com.edusistem.core.exam.domain.inputports.AnalyzeExamUseCase;
import com.edusistem.core.exam.domain.inputports.ManageExamVersionsUseCase;
import com.edusistem.core.exam.domain.outputports.ExamRepositoryPort;
import com.edusistem.core.exam.domain.outputports.ExamSubmissionRepositoryPort;
import com.edusistem.core.exam.domain.service.ExamScorer;
import com.edusistem.core.exam.domain.service.ExamVersionGenerator;
import com.edusistem.core.exam.domain.service.ItemAnalyzer;
import com.edusistem.core.exam.domain.vo.ExamVersionView;
import com.edusistem.core.exam.domain.vo.ItemAnalysis;
import com.edusistem.core.exam.domain.vo.KeyChangeResult;
import com.edusistem.core.grading.domain.entity.GradingScale;
import com.edusistem.core.shared.application.transaction.UseCaseTransactional;
import com.edusistem.core.shared.domain.exceptions.BusinessRuleException;
import com.edusistem.core.shared.domain.exceptions.ConflictException;
import com.edusistem.core.shared.domain.exceptions.InvalidRequestException;
import com.edusistem.core.shared.domain.exceptions.ResourceNotFoundException;
import java.math.BigDecimal;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Calidad del examen: análisis de preguntas, corrección de clave / anulación con recalificación y versiones A-D. */
public class ExamQualityService implements AnalyzeExamUseCase, ManageExamVersionsUseCase {

    private final ExamContextLoader loader;
    private final ExamRepositoryPort exams;
    private final ExamSubmissionRepositoryPort submissions;
    private final RecordAuditUseCase audit;

    public ExamQualityService(ExamContextLoader loader, ExamRepositoryPort exams,
                              ExamSubmissionRepositoryPort submissions, RecordAuditUseCase audit) {
        this.loader = loader;
        this.exams = exams;
        this.submissions = submissions;
        this.audit = audit;
    }

    @Override
    public ItemAnalysis analyze(Long teacherId, Long examId) {
        ExamContext ctx = loader.load(teacherId, examId);
        return ItemAnalyzer.analyze(ctx.exam(), ctx.evaluation().getName(), ctx.evaluation().getMaximumScore(),
                submissions.findByExamId(examId));
    }

    @Override
    @UseCaseTransactional
    public KeyChangeResult changeKey(ExamCommands.ChangeQuestionKey command) {
        ExamContext ctx = loader.load(command.teacherId(), command.examId());
        ExamQuestion question = ctx.exam().questionByNumber(command.questionNumber());
        if (question == null) {
            throw ResourceNotFoundException.of("Question", command.questionNumber());
        }
        String option = command.correctOption() == null || command.correctOption().isBlank()
                ? question.getCorrectOption() : command.correctOption().trim().toUpperCase(Locale.ROOT);
        if (!question.hasOption(option)) {
            throw new InvalidRequestException("INVALID_CORRECT_OPTION",
                    "Question " + question.getQuestionNumber() + " has no option " + option);
        }
        boolean voided = command.voided() != null ? command.voided() : question.isVoided();
        if (option.equals(question.getCorrectOption()) && voided == question.isVoided()) {
            return new KeyChangeResult(question.getQuestionNumber(), option, voided, 0, 0);
        }
        List<ExamSubmission> toRescore = submissions.findByExamId(command.examId()).stream()
                .filter(s -> !s.getAnswers().isEmpty() && s.getScore() != null).toList();
        GradingScale scale = toRescore.isEmpty() ? null
                : loader.requireScale(ctx.evaluation().getTeachingPeriodId());

        exams.updateQuestionKey(question.getId(), option, voided);
        Exam updated = exams.findById(command.examId()).orElseThrow();
        int gradesChanged = 0;
        for (ExamSubmission s : toRescore) {
            BigDecimal before = s.getFinalGrade();
            s.applyScore(ExamScorer.score(updated.getQuestions(), s.getAnswers()), scale,
                    ctx.evaluation().getMaximumScore());
            submissions.save(s);
            if (!Objects.equals(before, s.getFinalGrade())
                    && (before == null || s.getFinalGrade() == null || before.compareTo(s.getFinalGrade()) != 0)) {
                gradesChanged++;
            }
        }
        audit.success(command.teacherId(), AuditAction.UPDATE, ExamService.target(command.examId(), ctx.evaluation()),
                "Q" + question.getQuestionNumber() + ": key " + question.getCorrectOption() + " -> " + option
                        + ", voided " + question.isVoided() + " -> " + voided + "; " + toRescore.size()
                        + " submission(s) rescored, " + gradesChanged + " grade(s) changed"
                        + (command.reason() == null || command.reason().isBlank() ? "" : "; reason: " + command.reason().trim()));
        return new KeyChangeResult(question.getQuestionNumber(), option, voided, toRescore.size(), gradesChanged);
    }

    @Override
    @UseCaseTransactional
    public List<ExamVersionView> generate(ExamCommands.GenerateVersions command) {
        ExamContext ctx = loader.load(command.teacherId(), command.examId());
        if (!ctx.exam().isReady()) {
            throw new BusinessRuleException("EXAM_NOT_READY", "Define all the exam questions before creating versions");
        }
        requireNoSubmissions(command.examId());
        List<ExamVersion> versions = ExamVersionGenerator.generate(ctx.exam(), command.count(),
                command.shuffleQuestions(), command.shuffleOptions(), new SecureRandom());
        exams.replaceVersions(command.examId(), versions);
        audit.success(command.teacherId(), AuditAction.UPDATE, ExamService.target(command.examId(), ctx.evaluation()),
                versions.size() + " versions (questions shuffled " + command.shuffleQuestions() + ", options shuffled "
                        + command.shuffleOptions() + ")");
        return views(ctx.exam(), exams.findVersions(command.examId()));
    }

    @Override
    public List<ExamVersionView> list(Long teacherId, Long examId) {
        ExamContext ctx = loader.load(teacherId, examId);
        return views(ctx.exam(), exams.findVersions(examId));
    }

    @Override
    @UseCaseTransactional
    public void delete(Long teacherId, Long examId) {
        ExamContext ctx = loader.load(teacherId, examId);
        requireNoSubmissions(examId);
        exams.replaceVersions(examId, List.of());
        audit.success(teacherId, AuditAction.UPDATE, ExamService.target(examId, ctx.evaluation()), "versions removed");
    }

    private void requireNoSubmissions(Long examId) {
        if (exams.hasSubmissions(examId)) {
            throw new ConflictException("EXAM_HAS_SUBMISSIONS",
                    "The versions cannot change because answer sheets were already processed");
        }
    }

    private static List<ExamVersionView> views(Exam exam, List<ExamVersion> versions) {
        List<ExamVersionView> result = new ArrayList<>();
        for (ExamVersion v : versions) {
            List<ExamVersionView.KeyEntry> key = new ArrayList<>();
            for (ExamQuestion printed : v.printedQuestions(exam)) {
                key.add(new ExamVersionView.KeyEntry(printed.getQuestionNumber(),
                        v.originalQuestion(printed.getQuestionNumber()), printed.getCorrectOption(), printed.isVoided()));
            }
            result.add(new ExamVersionView(v.getCode(), key));
        }
        return result;
    }
}
