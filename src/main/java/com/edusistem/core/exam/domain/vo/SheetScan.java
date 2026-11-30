package com.edusistem.core.exam.domain.vo;

import com.edusistem.core.exam.domain.exceptions.AnswerSheetProcessingException;

/**
 * Resultado de analizar una imagen una sola vez: el QR (nulo si no se detectó) y la lectura de burbujas, o el motivo
 * por el que la hoja no pudo leerse ({@code readErrorCode}/{@code readErrorMessage}).
 */
public record SheetScan(String qrText, BubbleReading reading, String readErrorCode, String readErrorMessage) {

    public static SheetScan read(String qrText, BubbleReading reading) {
        return new SheetScan(qrText, reading, null, null);
    }

    public static SheetScan unreadable(String qrText, AnswerSheetProcessingException error) {
        return new SheetScan(qrText, null, error.getCode(), error.getMessage());
    }

    /** Se detectaron los marcadores de la hoja y se midieron sus burbujas. */
    public boolean isReadable() {
        return reading != null;
    }

    /** @throws AnswerSheetProcessingException con el motivo original si la hoja no pudo leerse */
    public BubbleReading requireReading() {
        if (reading == null) {
            throw new AnswerSheetProcessingException(readErrorCode, readErrorMessage);
        }
        return reading;
    }
}
