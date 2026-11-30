package com.edusistem.core.assistant.application.use_case.service;

import com.edusistem.core.academic.domain.outputports.TeachingPeriodRepositoryPort;
import com.edusistem.core.academic.domain.vo.TeachingPeriodView;
import com.edusistem.core.assistant.domain.inputports.QueryAtRiskStudentsUseCase;
import com.edusistem.core.assistant.domain.service.RiskAssessor;
import com.edusistem.core.assistant.domain.vo.AtRiskReport;
import com.edusistem.core.assistant.domain.vo.AtRiskReport.Reason;
import com.edusistem.core.assistant.domain.vo.AtRiskReport.ReasonCode;
import com.edusistem.core.assistant.domain.vo.AtRiskReport.Severity;
import com.edusistem.core.assistant.domain.vo.ClassRef;
import com.edusistem.core.assistant.domain.vo.RiskThresholds;
import com.edusistem.core.evaluation.domain.entity.Evaluation;
import com.edusistem.core.evaluation.domain.entity.EvaluationCategory;
import com.edusistem.core.evaluation.domain.enums.EvaluationCategoryCode;
import com.edusistem.core.evaluation.domain.outputports.EvaluationCategoryRepositoryPort;
import com.edusistem.core.evaluation.domain.outputports.EvaluationRepositoryPort;
import com.edusistem.core.grading.domain.entity.GradingConfiguration;
import com.edusistem.core.grading.domain.entity.GradingScale;
import com.edusistem.core.grading.domain.entity.GradingWeight;
import com.edusistem.core.grading.domain.outputports.EvaluationResultsPort;
import com.edusistem.core.grading.domain.outputports.GradingConfigurationRepositoryPort;
import com.edusistem.core.grading.domain.outputports.GradingScaleRepositoryPort;
import com.edusistem.core.grading.domain.vo.EvaluationResult;
import com.edusistem.core.shared.application.service.OwnershipGuard;
import com.edusistem.core.shared.domain.vo.PageResult;
import com.edusistem.core.student.domain.entity.Student;
import com.edusistem.core.student.domain.outputports.StudentRepositoryPort;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Alertas tempranas: nota proyectada baja, inasistencias, trabajos sin entregar y caída frente al periodo anterior. */
public class AtRiskService implements QueryAtRiskStudentsUseCase {

    private final TeachingPeriodRepositoryPort teachingPeriods;
    private final GradingConfigurationRepositoryPort configurations;
    private final GradingScaleRepositoryPort scales;
    private final EvaluationResultsPort results;
    private final EvaluationRepositoryPort evaluations;
    private final EvaluationCategoryRepositoryPort categories;
    private final StudentRepositoryPort students;
    private final OwnershipGuard guard;
    private final Clock clock;
    private final ZoneId schoolZone;

    public AtRiskService(TeachingPeriodRepositoryPort teachingPeriods, GradingConfigurationRepositoryPort configurations,
                         GradingScaleRepositoryPort scales, EvaluationResultsPort results,
                         EvaluationRepositoryPort evaluations, EvaluationCategoryRepositoryPort categories,
                         StudentRepositoryPort students, OwnershipGuard guard, Clock clock, ZoneId schoolZone) {
        this.teachingPeriods = teachingPeriods;
        this.configurations = configurations;
        this.scales = scales;
        this.results = results;
        this.evaluations = evaluations;
        this.categories = categories;
        this.students = students;
        this.guard = guard;
        this.clock = clock;
        this.schoolZone = schoolZone;
    }

    private record Grading(GradingConfiguration configuration, GradingScale scale) {

        Map<Long, BigDecimal> weights() {
            return configuration.getWeights().stream()
                    .collect(Collectors.toMap(GradingWeight::getEvaluationCategoryId, GradingWeight::getWeight));
        }
    }

    @Override
    public AtRiskReport atRisk(Long teacherId, Long teachingPeriodId, RiskThresholds thresholds) {
        RiskThresholds t = thresholds != null ? thresholds : RiskThresholds.DEFAULT;
        LocalDateTime now = LocalDateTime.now(clock.withZone(schoolZone));
        LocalDate today = now.toLocalDate();
        List<TeachingPeriodView> all = PageResult.collectAll(p -> teachingPeriods.findViewsByTeacherId(teacherId, null,
                null, p));
        List<TeachingPeriodView> selected;
        if (teachingPeriodId != null) {
            guard.requireTeachingPeriod(teacherId, teachingPeriodId);
            selected = List.of(teachingPeriods.findViewById(teachingPeriodId).orElseThrow());
        } else {
            selected = all.stream().filter(p -> !today.isBefore(p.startDate()) && !today.isAfter(p.endDate())).toList();
        }
        Long attendanceCategory = categories.findByName(EvaluationCategoryCode.ATTENDANCE.name())
                .map(EvaluationCategory::getId).orElse(-1L);

        List<AtRiskReport.AtRiskStudent> flagged = new ArrayList<>();
        List<ClassRef> withoutConfiguration = new ArrayList<>();
        for (TeachingPeriodView period : selected) {
            ClassRef classRef = new ClassRef(period.id(), period.subjectName(), period.gradeName(), period.groupName());
            Optional<Grading> grading = grading(period.id());
            if (grading.isEmpty()) {
                withoutConfiguration.add(classRef);
            }
            Map<Long, Evaluation> evaluationsById = evaluations.findByTeachingPeriodId(period.id()).stream()
                    .collect(Collectors.toMap(Evaluation::getId, Function.identity()));
            Set<Long> due = evaluationsById.values().stream()
                    .filter(e -> e.getEvaluationDate() != null && !e.getEvaluationDate().isAfter(now))
                    .map(Evaluation::getId).collect(Collectors.toSet());
            Map<Long, List<EvaluationResult>> byStudent = results.findByTeachingPeriodId(period.id()).stream()
                    .collect(Collectors.groupingBy(EvaluationResult::studentId));
            Map<Long, BigDecimal> previous = previousFractions(all, period);

            for (Student student : students.findActiveByGroupId(period.groupId())) {
                List<EvaluationResult> own = byStudent.getOrDefault(student.getId(), List.of());
                assess(classRef, student, own, grading.orElse(null), due, evaluationsById, attendanceCategory,
                        previous.get(student.getId()), t).ifPresent(flagged::add);
            }
        }
        flagged.sort(Comparator.comparing(AtRiskReport.AtRiskStudent::severity)
                .thenComparing(s -> s.projectedGrade() == null ? BigDecimal.valueOf(Long.MAX_VALUE) : s.projectedGrade())
                .thenComparing(AtRiskReport.AtRiskStudent::studentName));
        return new AtRiskReport(today, t, flagged, withoutConfiguration);
    }

    private Optional<AtRiskReport.AtRiskStudent> assess(ClassRef classRef, Student student, List<EvaluationResult> own,
                                                        Grading grading, Set<Long> due,
                                                        Map<Long, Evaluation> evaluationsById, Long attendanceCategory,
                                                        BigDecimal previousFraction, RiskThresholds t) {
        List<Reason> reasons = new ArrayList<>();
        BigDecimal projectedGrade = null;
        BigDecimal passingGrade = null;
        BigDecimal previousGrade = null;
        if (grading != null) {
            GradingScale scale = grading.scale();
            BigDecimal fraction = RiskAssessor.projectedFraction(grading.weights(), own, due);
            passingGrade = grading.configuration().getPassingGrade();
            BigDecimal passingFraction = passingGrade != null ? scale.toFraction(passingGrade) : t.defaultPassingFraction();
            if (fraction != null) {
                projectedGrade = scale.fromFraction(fraction);
                if (fraction.compareTo(passingFraction) < 0) {
                    reasons.add(new Reason(ReasonCode.LOW_PROJECTED_GRADE, "Va con " + plain(projectedGrade)
                            + ", por debajo de " + plain(passingGrade != null ? passingGrade
                            : scale.fromFraction(passingFraction))));
                }
                if (previousFraction != null && previousFraction.subtract(fraction).compareTo(t.gradeDrop()) >= 0) {
                    previousGrade = scale.fromFraction(previousFraction);
                    reasons.add(new Reason(ReasonCode.GRADE_DROP, "Bajó de " + plain(previousGrade) + " a "
                            + plain(projectedGrade) + " frente al periodo anterior"));
                }
            }
        }
        int absences = RiskAssessor.absences(own, attendanceCategory);
        int sessions = RiskAssessor.attendanceSessions(own, attendanceCategory);
        if (absences >= t.absences()) {
            reasons.add(new Reason(ReasonCode.FREQUENT_ABSENCES, absences + " inasistencias sin excusa de "
                    + sessions + " clases"));
        }
        List<String> missing = RiskAssessor.missingEvaluations(own, attendanceCategory, due).stream()
                .map(id -> evaluationsById.get(id).getName()).toList();
        if (missing.size() >= t.missingEvaluations()) {
            reasons.add(new Reason(ReasonCode.MISSING_WORK, missing.size() + " evaluaciones vencidas sin nota"));
        }
        if (reasons.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new AtRiskReport.AtRiskStudent(classRef, student.getId(), student.getStudentCode(),
                student.fullName(), severity(reasons), projectedGrade, passingGrade, previousGrade, absences, sessions,
                missing, reasons));
    }

    /** La nota baja pesa doble: con ella y cualquier otro motivo la alerta es alta. */
    private static Severity severity(List<Reason> reasons) {
        int score = reasons.stream().mapToInt(r -> r.code() == ReasonCode.LOW_PROJECTED_GRADE ? 2 : 1).sum();
        return score >= 3 ? Severity.HIGH : score == 2 ? Severity.MEDIUM : Severity.LOW;
    }

    private Optional<Grading> grading(Long teachingPeriodId) {
        return configurations.findByTeachingPeriodId(teachingPeriodId)
                .filter(c -> c.totalWeight().signum() > 0)
                .flatMap(c -> scales.findById(c.getGradingScaleId()).map(s -> new Grading(c, s)));
    }

    /** Logro de cada estudiante en el periodo anterior de la misma asignatura y grupo (todo cuenta: ya cerró). */
    private Map<Long, BigDecimal> previousFractions(List<TeachingPeriodView> all, TeachingPeriodView current) {
        Optional<TeachingPeriodView> previous = all.stream()
                .filter(p -> p.teachingAssignmentId().equals(current.teachingAssignmentId())
                        && p.endDate().isBefore(current.startDate()))
                .max(Comparator.comparing(TeachingPeriodView::endDate));
        if (previous.isEmpty()) {
            return Map.of();
        }
        Optional<Grading> grading = grading(previous.get().id());
        if (grading.isEmpty()) {
            return Map.of();
        }
        Map<Long, BigDecimal> weights = grading.get().weights();
        Set<Long> everything = new HashSet<>();
        Map<Long, List<EvaluationResult>> byStudent = results.findByTeachingPeriodId(previous.get().id()).stream()
                .peek(r -> everything.add(r.evaluationId()))
                .collect(Collectors.groupingBy(EvaluationResult::studentId));
        Map<Long, BigDecimal> fractions = new java.util.HashMap<>();
        byStudent.forEach((studentId, list) -> {
            BigDecimal f = RiskAssessor.projectedFraction(weights, list, everything);
            if (f != null) {
                fractions.put(studentId, f);
            }
        });
        return fractions;
    }

    private static String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }
}
