package com.edusistem.core.assistant.domain.service;

import com.edusistem.core.grading.domain.vo.EvaluationResult;
import java.math.BigDecimal;
import java.math.MathContext;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Cálculos de las alertas tempranas, sin dependencias de infraestructura. */
public final class RiskAssessor {

    private RiskAssessor() {
    }

    /**
     * Logro proyectado (0..1) con los resultados que ya cuentan: los calificados y los vencidos ({@code due}), estos
     * con 0 si no tienen nota. Cada categoría pesa lo de la configuración; las categorías sin nada que contar se
     * dejan fuera y su peso se reparte entre las demás. Nulo si no hay nada que contar.
     */
    public static BigDecimal projectedFraction(Map<Long, BigDecimal> weightsByCategory, List<EvaluationResult> results,
                                               Set<Long> due) {
        BigDecimal weighted = BigDecimal.ZERO;
        BigDecimal usedWeight = BigDecimal.ZERO;
        for (var entry : weightsByCategory.entrySet()) {
            if (entry.getValue() == null || entry.getValue().signum() <= 0) {
                continue;
            }
            BigDecimal earned = BigDecimal.ZERO;
            BigDecimal maximum = BigDecimal.ZERO;
            for (EvaluationResult r : results) {
                if (!r.categoryId().equals(entry.getKey()) || r.excluded()
                        || (r.earned() == null && (r.pending() || !due.contains(r.evaluationId())))) {
                    continue;
                }
                earned = earned.add(r.earned() == null ? BigDecimal.ZERO : r.earned().min(r.maximum()));
                maximum = maximum.add(r.maximum());
            }
            if (maximum.signum() > 0) {
                weighted = weighted.add(entry.getValue().multiply(earned.divide(maximum, MathContext.DECIMAL64)));
                usedWeight = usedWeight.add(entry.getValue());
            }
        }
        return usedWeight.signum() == 0 ? null : weighted.divide(usedWeight, MathContext.DECIMAL64);
    }

    /** Inasistencias sin excusa (asistencia registrada con 0). */
    public static int absences(List<EvaluationResult> results, Long attendanceCategoryId) {
        return (int) results.stream().filter(r -> r.categoryId().equals(attendanceCategoryId) && !r.excluded()
                && r.earned() != null && r.earned().signum() == 0).count();
    }

    /** Sesiones de asistencia con registro (presente o ausente) del estudiante. */
    public static int attendanceSessions(List<EvaluationResult> results, Long attendanceCategoryId) {
        return (int) results.stream().filter(r -> r.categoryId().equals(attendanceCategoryId) && !r.excluded()
                && r.earned() != null).count();
    }

    /**
     * Evaluaciones vencidas (no de asistencia) sin nota. Un examen con la hoja en revisión no cuenta: es trabajo del
     * docente, no del estudiante.
     */
    public static List<Long> missingEvaluations(List<EvaluationResult> results, Long attendanceCategoryId,
                                                Set<Long> due) {
        return results.stream().filter(r -> !r.categoryId().equals(attendanceCategoryId) && !r.excluded()
                && !r.pending() && r.earned() == null && due.contains(r.evaluationId()))
                .map(EvaluationResult::evaluationId).toList();
    }
}
