package com.edusistem.core.assistant.domain.vo;

import com.edusistem.core.shared.domain.exceptions.InvalidRequestException;
import java.math.BigDecimal;

/**
 * Umbrales de las alertas. {@code absences}: inasistencias sin excusa desde las que se alerta.
 * {@code missingEvaluations}: evaluaciones vencidas sin nota. {@code gradeDrop}: caída de logro (0..1) frente al
 * periodo anterior. {@code defaultPassingFraction}: logro mínimo (0..1) cuando la clase no define nota mínima.
 */
public record RiskThresholds(int absences, int missingEvaluations, BigDecimal gradeDrop,
                             BigDecimal defaultPassingFraction) {

    public static final RiskThresholds DEFAULT = new RiskThresholds(3, 2, new BigDecimal("0.15"), new BigDecimal("0.60"));

    public static RiskThresholds of(Integer absences, Integer missingEvaluations, BigDecimal gradeDrop) {
        RiskThresholds t = new RiskThresholds(absences != null ? absences : DEFAULT.absences,
                missingEvaluations != null ? missingEvaluations : DEFAULT.missingEvaluations,
                gradeDrop != null ? gradeDrop : DEFAULT.gradeDrop, DEFAULT.defaultPassingFraction);
        if (t.absences < 1 || t.missingEvaluations < 1 || t.gradeDrop.signum() <= 0
                || t.gradeDrop.compareTo(BigDecimal.ONE) >= 0) {
            throw new InvalidRequestException("INVALID_THRESHOLDS",
                    "absences and missingEvaluations must be at least 1 and gradeDrop between 0 and 1");
        }
        return t;
    }
}
