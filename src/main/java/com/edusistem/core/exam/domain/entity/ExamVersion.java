package com.edusistem.core.exam.domain.entity;

import com.edusistem.core.exam.domain.exceptions.AnswerSheetProcessingException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Una versión (A, B, C, D) de un examen: las mismas preguntas en otro orden y/o con las opciones en otro orden. La hoja
 * de respuestas es igual en todas; el QR indica la versión y al leerla cada respuesta se traduce a la numeración y
 * letras originales, así que la nota, la revisión y el análisis de preguntas trabajan siempre sobre el examen original.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ExamVersion {

    public static final int MAX_VERSIONS = 4;

    private Long id;
    private Long examId;
    private String code;
    /** Posición impresa (índice 0) → número original de la pregunta. */
    private List<Integer> questionOrder;
    /** Posición impresa (índice 0) → letras originales en el orden en que se imprimen ("CAB" = A impresa es la C). */
    private List<String> optionOrders;
    private LocalDateTime createdAt;

    public static String codeFor(int index) {
        return String.valueOf((char) ('A' + index));
    }

    public boolean isIdentity() {
        for (int i = 0; i < questionOrder.size(); i++) {
            String letters = optionOrders.get(i);
            if (questionOrder.get(i) != i + 1 || !letters.equals(identityLetters(letters.length()))) {
                return false;
            }
        }
        return true;
    }

    /** Número original de la pregunta impresa en la posición {@code printedNumber} (base 1). */
    public int originalQuestion(int printedNumber) {
        requirePosition(printedNumber);
        return questionOrder.get(printedNumber - 1);
    }

    /** Letra original de la opción impresa como {@code printedLetter} en la posición {@code printedNumber}. */
    public String originalLetter(int printedNumber, String printedLetter) {
        if (printedLetter == null) {
            return null;
        }
        requirePosition(printedNumber);
        String letters = optionOrders.get(printedNumber - 1);
        int index = printedLetter.charAt(0) - 'A';
        if (index < 0 || index >= letters.length()) {
            throw new AnswerSheetProcessingException("SHEET_READ_ERROR", "The sheet reading does not match the exam");
        }
        return String.valueOf(letters.charAt(index));
    }

    /** Letra con la que se imprime la opción original {@code originalLetter} de la pregunta en {@code printedNumber}. */
    public String printedLetter(int printedNumber, String originalLetter) {
        int index = optionOrders.get(printedNumber - 1).indexOf(originalLetter);
        return index < 0 ? null : codeFor(index);
    }

    /** Las preguntas como se imprimen en esta versión: renumeradas, con las opciones reordenadas y su clave. */
    public List<ExamQuestion> printedQuestions(Exam exam) {
        List<ExamQuestion> printed = new ArrayList<>();
        for (int p = 1; p <= questionOrder.size(); p++) {
            ExamQuestion original = exam.questionByNumber(originalQuestion(p));
            String letters = optionOrders.get(p - 1);
            List<ExamQuestionOption> options = new ArrayList<>();
            for (int i = 0; i < letters.length(); i++) {
                String originalLetter = String.valueOf(letters.charAt(i));
                String text = original.getOptions().stream().filter(o -> o.getOptionLetter().equals(originalLetter))
                        .findFirst().map(ExamQuestionOption::getOptionText).orElse("");
                options.add(ExamQuestionOption.builder().optionLetter(codeFor(i)).optionText(text).build());
            }
            printed.add(ExamQuestion.builder().id(original.getId()).questionNumber(p)
                    .statement(original.getStatement()).points(original.getPoints()).voided(original.isVoided())
                    .correctOption(printedLetter(p, original.getCorrectOption())).options(options).build());
        }
        return printed;
    }

    public String serializedQuestionOrder() {
        return String.join(",", questionOrder.stream().map(String::valueOf).toList());
    }

    public String serializedOptionOrders() {
        return String.join("|", optionOrders);
    }

    public static List<Integer> parseQuestionOrder(String value) {
        return Arrays.stream(value.split(",")).map(String::trim).map(Integer::valueOf).toList();
    }

    public static List<String> parseOptionOrders(String value) {
        return List.of(value.split("\\|"));
    }

    static String identityLetters(int count) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < count; i++) {
            sb.append((char) ('A' + i));
        }
        return sb.toString();
    }

    private void requirePosition(int printedNumber) {
        if (printedNumber < 1 || printedNumber > questionOrder.size()) {
            throw new AnswerSheetProcessingException("SHEET_READ_ERROR", "The sheet reading does not match the exam");
        }
    }
}
