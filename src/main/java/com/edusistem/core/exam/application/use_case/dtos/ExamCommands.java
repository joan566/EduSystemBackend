package com.edusistem.core.exam.application.use_case.dtos;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public final class ExamCommands {

    private ExamCommands() {
    }

    public record OptionInput(String letter, String text) {
    }

    /** {@code points} es opcional: por defecto maximumScore / número de preguntas. */
    public record QuestionInput(int questionNumber, String statement, String correctOption, BigDecimal points,
                                List<OptionInput> options) {
    }

    /** {@code maximumScore} es opcional (por defecto 1 punto por pregunta); {@code questions} es opcional. */
    public record Create(Long teacherId, Long teachingPeriodId, String name, String description,
                         LocalDateTime evaluationDate, BigDecimal maximumScore, int numberOfQuestions,
                         List<QuestionInput> questions) {
    }

    public record Update(Long teacherId, Long examId, String name, String description, LocalDateTime evaluationDate) {
    }

    public record ReplaceQuestions(Long teacherId, Long examId, List<QuestionInput> questions) {
    }

    /** Crea el examen con las preguntas del documento; {@code maximumScore} es opcional como en {@link Create}. */
    public record CreateFromDocument(Long teacherId, Long teachingPeriodId, String name, String description,
                                     LocalDateTime evaluationDate, BigDecimal maximumScore, byte[] content) {
    }

    public record ReplaceQuestionsFromDocument(Long teacherId, Long examId, byte[] content) {
    }

    /**
     * Corrige la clave o anula una pregunta y recalifica todas las hojas ya leídas. {@code correctOption} y
     * {@code voided} nulos conservan el valor actual.
     */
    public record ChangeQuestionKey(Long teacherId, Long examId, int questionNumber, String correctOption,
                                    Boolean voided, String reason) {
    }

    /** {@code count} versiones (2 a 4) barajando preguntas y/u opciones. */
    public record GenerateVersions(Long teacherId, Long examId, int count, boolean shuffleQuestions,
                                   boolean shuffleOptions) {
    }

    /**
     * Borrador de preguntas con IA. {@code sourceText}: material de clase opcional en el que basarse;
     * {@code gradeLevel} y {@code subjectName}: contexto opcional; {@code difficulty}: BASIC, MIXED (por defecto) o
     * ADVANCED.
     */
    public record GenerateQuestions(Long teacherId, String topic, String sourceText, int numberOfQuestions,
                                    int optionCount, String gradeLevel, String subjectName, String difficulty) {
    }
}
