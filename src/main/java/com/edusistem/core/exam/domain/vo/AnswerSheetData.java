package com.edusistem.core.exam.domain.vo;

/**
 * Datos impresos en una hoja de respuestas. {@code booklet}: cuadernillo que va detrás de esta hoja (el de su versión
 * del examen); nulo = el que se pase al renderizar, si hay.
 */
public record AnswerSheetData(String examName, String subjectName, String groupName, String studentName,
                              String studentCode, String qrContent, AnswerSheetLayout layout,
                              QuestionBookletData booklet) {

    public AnswerSheetData(String examName, String subjectName, String groupName, String studentName,
                           String studentCode, String qrContent, AnswerSheetLayout layout) {
        this(examName, subjectName, groupName, studentName, studentCode, qrContent, layout, null);
    }
}
