package com.edusistem.core.assistant.domain.vo;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Estudiantes que conviene atender, por clase. {@code classesWithoutConfiguration}: clases sin escala ni pesos, en las
 * que no se puede proyectar la nota (sí se revisan inasistencias y trabajos pendientes).
 */
public record AtRiskReport(LocalDate date, RiskThresholds thresholds, List<AtRiskStudent> students,
                           List<ClassRef> classesWithoutConfiguration) {

    public enum Severity { HIGH, MEDIUM, LOW }

    public enum ReasonCode {
        /** La nota proyectada con lo calificado hasta hoy está por debajo de la mínima. */
        LOW_PROJECTED_GRADE,
        /** Inasistencias sin excusa por encima del umbral. */
        FREQUENT_ABSENCES,
        /** Evaluaciones vencidas sin nota. */
        MISSING_WORK,
        /** El logro cayó frente al periodo anterior de la misma clase. */
        GRADE_DROP
    }

    public record Reason(ReasonCode code, String message) {
    }

    /**
     * {@code projectedGrade}: nota del periodo si sigue como va (solo cuenta lo vencido o ya calificado; lo vencido sin
     * nota cuenta 0). {@code previousGrade}: nota del periodo anterior de la misma asignatura y grupo, en su escala.
     */
    public record AtRiskStudent(ClassRef classRef, Long studentId, String studentCode, String studentName,
                                Severity severity, BigDecimal projectedGrade, BigDecimal passingGrade,
                                BigDecimal previousGrade, int absences, int attendanceSessions,
                                List<String> missingEvaluations, List<Reason> reasons) {
    }
}
