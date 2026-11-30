package com.edusistem.core.coursecopy.application.use_case.service;

import com.edusistem.core.academic.domain.outputports.TeachingPeriodRepositoryPort;
import com.edusistem.core.academic.domain.vo.TeachingPeriodView;
import com.edusistem.core.activity.application.use_case.dtos.ActivityCommands;
import com.edusistem.core.activity.domain.inputports.ManageActivityUseCase;
import com.edusistem.core.activity.domain.vo.ActivityView;
import com.edusistem.core.audit.domain.enums.AuditAction;
import com.edusistem.core.audit.domain.inputports.RecordAuditUseCase;
import com.edusistem.core.audit.domain.vo.AuditTarget;
import com.edusistem.core.coursecopy.application.use_case.dtos.CopyCommands;
import com.edusistem.core.coursecopy.domain.inputports.CopyTeachingPeriodUseCase;
import com.edusistem.core.coursecopy.domain.vo.CopyResult;
import com.edusistem.core.coursecopy.domain.vo.CopyResult.ConfigurationOutcome;
import com.edusistem.core.evaluation.domain.entity.Evaluation;
import com.edusistem.core.evaluation.domain.entity.EvaluationCategory;
import com.edusistem.core.evaluation.domain.enums.EvaluationCategoryCode;
import com.edusistem.core.evaluation.domain.outputports.EvaluationCategoryRepositoryPort;
import com.edusistem.core.evaluation.domain.outputports.EvaluationRepositoryPort;
import com.edusistem.core.exam.application.use_case.dtos.ExamCommands;
import com.edusistem.core.exam.domain.entity.Exam;
import com.edusistem.core.exam.domain.inputports.ManageExamUseCase;
import com.edusistem.core.exam.domain.vo.ExamView;
import com.edusistem.core.gradebook.application.use_case.dtos.GradebookCommands;
import com.edusistem.core.gradebook.domain.entity.RubricCriterion;
import com.edusistem.core.gradebook.domain.inputports.ManageRubricUseCase;
import com.edusistem.core.grading.application.use_case.dtos.GradingCommands;
import com.edusistem.core.grading.domain.entity.GradingConfiguration;
import com.edusistem.core.grading.domain.inputports.ConfigureGradingUseCase;
import com.edusistem.core.grading.domain.outputports.GradingConfigurationRepositoryPort;
import com.edusistem.core.shared.application.service.OwnershipGuard;
import com.edusistem.core.shared.application.transaction.UseCaseTransactional;
import com.edusistem.core.shared.domain.exceptions.BusinessRuleException;
import com.edusistem.core.shared.domain.exceptions.InvalidRequestException;
import com.edusistem.core.shared.domain.vo.PageResult;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Copia la planeación de una clase (configuración de notas, actividades con rúbrica y exámenes con preguntas) a otras
 * clases del profesor. Usa los mismos casos de uso que la creación manual, así que aplica sus validaciones y deja el
 * mismo rastro de auditoría. Las fechas se corren según la diferencia entre el inicio de los periodos académicos.
 */
public class TeachingPeriodCopyService implements CopyTeachingPeriodUseCase {

    static final int MAX_TARGETS = 20;

    private final TeachingPeriodRepositoryPort teachingPeriods;
    private final EvaluationRepositoryPort evaluations;
    private final EvaluationCategoryRepositoryPort categories;
    private final GradingConfigurationRepositoryPort configurations;
    private final ConfigureGradingUseCase configureGrading;
    private final ManageActivityUseCase activities;
    private final ManageRubricUseCase rubrics;
    private final ManageExamUseCase exams;
    private final OwnershipGuard guard;
    private final RecordAuditUseCase audit;

    public TeachingPeriodCopyService(TeachingPeriodRepositoryPort teachingPeriods, EvaluationRepositoryPort evaluations,
                                     EvaluationCategoryRepositoryPort categories,
                                     GradingConfigurationRepositoryPort configurations,
                                     ConfigureGradingUseCase configureGrading, ManageActivityUseCase activities,
                                     ManageRubricUseCase rubrics, ManageExamUseCase exams, OwnershipGuard guard,
                                     RecordAuditUseCase audit) {
        this.teachingPeriods = teachingPeriods;
        this.evaluations = evaluations;
        this.categories = categories;
        this.configurations = configurations;
        this.configureGrading = configureGrading;
        this.activities = activities;
        this.rubrics = rubrics;
        this.exams = exams;
        this.guard = guard;
        this.audit = audit;
    }

    @Override
    @UseCaseTransactional
    public CopyResult copy(CopyCommands.CopyTeachingPeriod command) {
        Long teacherId = command.teacherId();
        guard.requireTeachingPeriod(teacherId, command.sourceTeachingPeriodId());
        if (!command.gradingConfiguration() && !command.activities() && !command.exams()) {
            throw new InvalidRequestException("NOTHING_TO_COPY",
                    "Choose at least one of gradingConfiguration, activities or exams");
        }
        Set<Long> targets = new LinkedHashSet<>(command.targetTeachingPeriodIds() == null ? List.of()
                : command.targetTeachingPeriodIds());
        targets.remove(null);
        if (targets.isEmpty() || targets.size() > MAX_TARGETS) {
            throw new InvalidRequestException("INVALID_TARGETS",
                    "Choose between 1 and " + MAX_TARGETS + " target classes");
        }
        if (targets.contains(command.sourceTeachingPeriodId())) {
            throw new InvalidRequestException("INVALID_TARGETS", "A class cannot be copied onto itself");
        }
        targets.forEach(id -> guard.requireTeachingPeriod(teacherId, id));

        TeachingPeriodView source = teachingPeriods.findViewById(command.sourceTeachingPeriodId()).orElseThrow();
        Optional<GradingConfiguration> sourceConfiguration =
                configurations.findByTeachingPeriodId(source.id());
        List<ActivityView> sourceActivities = command.activities()
                ? PageResult.collectAll(p -> activities.search(teacherId, source.id(), p)) : List.of();
        List<ExamView> sourceExams = command.exams()
                ? PageResult.collectAll(p -> exams.search(teacherId, source.id(), p)) : List.of();
        Long activityCategory = categoryId(EvaluationCategoryCode.ACTIVITIES);
        Long examCategory = categoryId(EvaluationCategoryCode.EXAMS);

        List<CopyResult.TargetResult> results = new ArrayList<>();
        for (Long targetId : targets) {
            TeachingPeriodView target = teachingPeriods.findViewById(targetId).orElseThrow();
            long shift = ChronoUnit.DAYS.between(source.startDate(), target.startDate());
            Set<String> taken = new HashSet<>();
            for (Evaluation e : evaluations.findByTeachingPeriodId(targetId)) {
                taken.add(key(e.getEvaluationCategoryId(), e.getName()));
            }
            List<String> skipped = new ArrayList<>();

            ConfigurationOutcome configuration = copyConfiguration(command, sourceConfiguration, targetId);

            int activitiesCopied = 0;
            int rubricsCopied = 0;
            for (ActivityView a : sourceActivities) {
                if (!taken.add(key(activityCategory, a.name()))) {
                    skipped.add(a.name());
                    continue;
                }
                ActivityView copy = activities.create(new ActivityCommands.Create(teacherId, targetId, a.name(),
                        a.description(), shifted(a.evaluationDate(), shift), a.maximumScore(), a.activityType()));
                activitiesCopied++;
                List<RubricCriterion> criteria = rubrics.get(teacherId, a.evaluationId());
                if (!criteria.isEmpty()) {
                    rubrics.save(new GradebookCommands.SaveRubric(teacherId, copy.evaluationId(), criteria.stream()
                            .map(c -> new GradebookCommands.CriterionInput(null, c.getName(), c.getWeight())).toList()));
                    rubricsCopied++;
                }
            }

            int examsCopied = 0;
            for (ExamView x : sourceExams) {
                if (!taken.add(key(examCategory, x.name()))) {
                    skipped.add(x.name());
                    continue;
                }
                Exam exam = exams.get(teacherId, x.examId()).exam();
                exams.create(new ExamCommands.Create(teacherId, targetId, x.name(), x.description(),
                        shifted(x.evaluationDate(), shift), x.maximumScore(), exam.getNumberOfQuestions(),
                        questionsOf(exam)));
                examsCopied++;
            }

            results.add(new CopyResult.TargetResult(targetId, target.label(), target.academicPeriodName(),
                    configuration, activitiesCopied, rubricsCopied, examsCopied, skipped, shift));
            audit.success(teacherId, AuditAction.CREATE, AuditTarget.inTeachingPeriod("TeachingPeriodCopy", targetId,
                            targetId, "Copia desde " + source.label()),
                    "configuration " + configuration + ", " + activitiesCopied + " activities, " + examsCopied
                            + " exams, " + skipped.size() + " skipped (source " + source.id() + ")");
        }
        return new CopyResult(source.id(), results);
    }

    private ConfigurationOutcome copyConfiguration(CopyCommands.CopyTeachingPeriod command,
                                                   Optional<GradingConfiguration> sourceConfiguration, Long targetId) {
        if (!command.gradingConfiguration()) {
            return ConfigurationOutcome.NOT_REQUESTED;
        }
        if (sourceConfiguration.isEmpty()) {
            return ConfigurationOutcome.NOT_IN_SOURCE;
        }
        if (configurations.findByTeachingPeriodId(targetId).isPresent() && !command.overwriteConfiguration()) {
            return ConfigurationOutcome.KEPT_EXISTING;
        }
        GradingConfiguration c = sourceConfiguration.get();
        configureGrading.save(new GradingCommands.SaveConfiguration(command.teacherId(), targetId,
                c.getGradingScaleId(), c.getWeights().stream()
                .map(w -> new GradingCommands.WeightInput(w.getEvaluationCategoryId(), w.getWeight())).toList(),
                c.getPassingGrade()));
        return ConfigurationOutcome.COPIED;
    }

    private static List<ExamCommands.QuestionInput> questionsOf(Exam exam) {
        if (!exam.isReady()) {
            return null;
        }
        return exam.getQuestions().stream().map(q -> new ExamCommands.QuestionInput(q.getQuestionNumber(),
                q.getStatement(), q.getCorrectOption(), q.getPoints(), q.getOptions().stream()
                .map(o -> new ExamCommands.OptionInput(o.getOptionLetter(), o.getOptionText())).toList())).toList();
    }

    private Long categoryId(EvaluationCategoryCode code) {
        return categories.findByName(code.name()).map(EvaluationCategory::getId)
                .orElseThrow(() -> new BusinessRuleException("CATEGORY_NOT_CONFIGURED",
                        "Evaluation category " + code + " is not configured"));
    }

    private static String key(Long categoryId, String name) {
        return categoryId + "|" + name.trim().toLowerCase(Locale.ROOT);
    }

    private static LocalDateTime shifted(LocalDateTime date, long days) {
        return date == null ? null : date.plusDays(days);
    }
}
