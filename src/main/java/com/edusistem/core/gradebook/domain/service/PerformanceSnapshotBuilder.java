package com.edusistem.core.gradebook.domain.service;

import com.edusistem.core.evaluation.domain.enums.EvaluationCategoryCode;
import com.edusistem.core.gradebook.domain.vo.EvaluationType;
import com.edusistem.core.gradebook.domain.vo.GradebookEntry;
import com.edusistem.core.gradebook.domain.vo.GradebookRow;
import com.edusistem.core.gradebook.domain.vo.PerformanceSnapshot;
import com.edusistem.core.gradebook.domain.vo.StudentGradeReport;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Resume el reporte de notas de un estudiante en un {@link PerformanceSnapshot} sin datos personales. */
public final class PerformanceSnapshotBuilder {

    /** Cambio de logro entre la primera y la segunda mitad de las evaluaciones que se considera tendencia. */
    private static final BigDecimal TREND = new BigDecimal("0.10");

    private PerformanceSnapshotBuilder() {
    }

    public static PerformanceSnapshot build(String subjectName, StudentGradeReport report, LocalDateTime now) {
        List<PerformanceSnapshot.EvaluationResult> graded = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        int sessions = 0;
        int absences = 0;
        BigDecimal earned = BigDecimal.ZERO;
        BigDecimal maximum = BigDecimal.ZERO;
        for (GradebookEntry e : report.evaluations()) {
            GradebookRow r = e.row();
            if (r.type() == EvaluationType.ATTENDANCE) {
                if (!r.excluded() && r.earned() != null) {
                    sessions++;
                    if (r.earned().signum() == 0) {
                        absences++;
                    }
                }
                continue;
            }
            if (r.earned() != null && !r.pending()) {
                BigDecimal achievement = fraction(r.earned(), r.maximumScore());
                graded.add(new PerformanceSnapshot.EvaluationResult(r.name(),
                        EvaluationCategoryCode.labelOf(e.categoryName()), achievement));
                earned = earned.add(r.earned().min(r.maximumScore()));
                maximum = maximum.add(r.maximumScore());
            } else if (r.earned() == null && !r.pending() && r.evaluationDate() != null
                    && !r.evaluationDate().isAfter(now)) {
                missing.add(r.name());
            }
        }
        List<PerformanceSnapshot.CategoryResult> categories = report.categories().stream()
                .filter(c -> c.evaluationCount() > 0)
                .map(c -> new PerformanceSnapshot.CategoryResult(EvaluationCategoryCode.labelOf(c.categoryName()),
                        c.weight(), c.achievement().setScale(2, RoundingMode.HALF_UP))).toList();
        BigDecimal achievement;
        if (report.periodGrade() != null && report.scale() != null) {
            achievement = report.scale().toFraction(report.periodGrade()).setScale(2, RoundingMode.HALF_UP);
        } else {
            achievement = maximum.signum() == 0 ? null : fraction(earned, maximum);
        }
        String scale = report.scale() == null ? null
                : plain(report.scale().getMinimumValue()) + " a " + plain(report.scale().getMaximumValue());
        return new PerformanceSnapshot(subjectName, scale, report.passingGrade(), report.periodGrade(), achievement,
                report.passing(), categories, graded, missing, sessions, absences, trend(graded));
    }

    private static PerformanceSnapshot.Trend trend(List<PerformanceSnapshot.EvaluationResult> graded) {
        if (graded.size() < 4) {
            return PerformanceSnapshot.Trend.UNKNOWN;
        }
        int half = graded.size() / 2;
        BigDecimal first = average(graded.subList(0, half));
        BigDecimal second = average(graded.subList(graded.size() - half, graded.size()));
        BigDecimal delta = second.subtract(first);
        if (delta.compareTo(TREND) >= 0) {
            return PerformanceSnapshot.Trend.IMPROVING;
        }
        if (delta.negate().compareTo(TREND) >= 0) {
            return PerformanceSnapshot.Trend.DECLINING;
        }
        return PerformanceSnapshot.Trend.STABLE;
    }

    private static BigDecimal average(List<PerformanceSnapshot.EvaluationResult> list) {
        return list.stream().map(PerformanceSnapshot.EvaluationResult::achievement).reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(list.size()), MathContext.DECIMAL64);
    }

    private static BigDecimal fraction(BigDecimal part, BigDecimal total) {
        return total.signum() == 0 ? BigDecimal.ZERO
                : part.divide(total, MathContext.DECIMAL64).min(BigDecimal.ONE).setScale(2, RoundingMode.HALF_UP);
    }

    private static String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }
}
