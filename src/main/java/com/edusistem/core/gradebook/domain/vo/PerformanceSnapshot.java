package com.edusistem.core.gradebook.domain.vo;

import java.math.BigDecimal;
import java.util.List;

/**
 * Desempeño de un estudiante en una clase, sin datos que lo identifiquen (ni nombre, ni código, ni comentarios libres
 * del docente): es lo único que se usa para redactar el borrador de su observación. Los logros son fracciones 0..1.
 * {@code achievement} y {@code periodGrade} son nulos si aún no hay nada calificado o la clase no está configurada.
 */
public record PerformanceSnapshot(String subjectName, String scaleLabel, BigDecimal passingGrade,
                                  BigDecimal periodGrade, BigDecimal achievement, Boolean passing,
                                  List<CategoryResult> categories, List<EvaluationResult> evaluations,
                                  List<String> missingEvaluations, int attendanceSessions, int absences,
                                  Trend trend) {

    public enum Trend { IMPROVING, STABLE, DECLINING, UNKNOWN }

    public record CategoryResult(String name, BigDecimal weight, BigDecimal achievement) {
    }

    /** Evaluación calificada, en orden de fecha. */
    public record EvaluationResult(String name, String category, BigDecimal achievement) {
    }
}
