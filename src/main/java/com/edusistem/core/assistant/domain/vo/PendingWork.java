package com.edusistem.core.assistant.domain.vo;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * Lo que el profesor tiene pendiente, calculado a partir de sus datos (no guarda nada): asistencia sin tomar en clases
 * del horario ya dictadas, evaluaciones vencidas con notas incompletas, hojas de examen por revisar y periodos que
 * cierran pronto.
 */
public record PendingWork(LocalDateTime generatedAt, List<MissingAttendance> missingAttendance,
                          List<UngradedEvaluation> ungradedEvaluations, List<ExamReview> examsToReview,
                          List<ClosingPeriod> closingPeriods) {

    public enum EvaluationKind { ACTIVITY, EXAM }

    /** Clase del horario (ya empezada) sin asistencia registrada ese día. */
    public record MissingAttendance(ClassRef classRef, LocalDate date, LocalTime startTime, LocalTime endTime) {
    }

    /**
     * Evaluación cuya fecha ya pasó y a la que le faltan notas: {@code graded} de {@code students} estudiantes activos
     * (en exámenes, hojas subidas).
     */
    public record UngradedEvaluation(ClassRef classRef, EvaluationKind kind, Long evaluationId, Long activityId,
                                     Long examId, String name, LocalDateTime evaluationDate, int students,
                                     int graded) {

        public int missing() {
            return Math.max(students - graded, 0);
        }
    }

    /** Examen con hojas que necesitan revisión manual ({@code reviewRequired}) o cuya lectura falló ({@code failed}). */
    public record ExamReview(ClassRef classRef, Long examId, Long evaluationId, String name, int reviewRequired,
                             int failed) {
    }

    /**
     * Clase cuyo periodo académico termina en los próximos días. {@code evaluationsWithMissingGrades}: evaluaciones
     * vencidas con notas incompletas; {@code studentsWithoutObservation}: estudiantes activos sin observación.
     */
    public record ClosingPeriod(ClassRef classRef, String academicPeriodName, LocalDate endDate, long daysLeft,
                                boolean configurationComplete, int students, int studentsWithoutObservation,
                                int evaluationsWithMissingGrades) {
    }
}
