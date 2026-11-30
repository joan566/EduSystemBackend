package com.edusistem.core.exam.domain.vo;

import java.util.List;

/** Una versión con su clave de respuestas en el orden impreso (para corregir a mano o verificar). */
public record ExamVersionView(String code, List<KeyEntry> key) {

    /** Pregunta impresa {@code printedNumber}: es la {@code originalNumber} del examen y su respuesta es {@code correctOption}. */
    public record KeyEntry(int printedNumber, int originalNumber, String correctOption, boolean voided) {
    }
}
