package com.edusistem.core.exam.domain.vo;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * Análisis de las preguntas de un examen con las hojas leídas (PROCESSED o REVIEW_REQUIRED). {@code difficulty}:
 * fracción que acertó (0..1). {@code discrimination}: acierto del 27 % con mejor puntaje menos el del 27 % con peor
 * puntaje (nulo con menos de 4 hojas); negativa = la pregunta la aciertan más los que peor van.
 */
public record ItemAnalysis(Long examId, String examName, int submissions, BigDecimal averageScore,
                           BigDecimal maximumScore, List<QuestionStats> questions) {

    public enum Flag {
        /** Anulada: suma a todos. */
        VOIDED,
        /** Menos del 30 % la acertó. */
        TOO_HARD,
        /** Más del 90 % la acertó. */
        TOO_EASY,
        /** La aciertan más los estudiantes con peor puntaje que los de mejor puntaje. */
        NEGATIVE_DISCRIMINATION,
        /** Un distractor se eligió más que la clave, también entre los de mejor puntaje: revisar la respuesta correcta. */
        POSSIBLE_WRONG_KEY
    }

    /** {@code optionCounts}: cuántos eligieron cada opción (A, B, ...), solo respuestas legibles o confirmadas. */
    public record QuestionStats(int questionNumber, String statement, String correctOption, boolean voided,
                                BigDecimal points, int answered, int correct, BigDecimal difficulty,
                                BigDecimal discrimination, Map<String, Integer> optionCounts, int blank,
                                int multipleMarks, int pendingReview, String mostChosenDistractor, List<Flag> flags) {
    }
}
