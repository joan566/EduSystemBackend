package com.edusistem.core.gradebook.domain.vo;

/**
 * Borrador de observación para que el docente lo revise y lo guarde (no se guarda solo). {@code source}: AI o
 * TEMPLATE. {@code warning}: por qué se usó la plantilla cuando se pidió IA (p. ej. AI_UNAVAILABLE).
 */
public record ObservationDraft(Long studentId, String studentCode, String studentName, String text, String source,
                               String existingObservation, String warning) {
}
