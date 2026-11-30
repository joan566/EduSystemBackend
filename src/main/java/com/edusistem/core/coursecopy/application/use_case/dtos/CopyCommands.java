package com.edusistem.core.coursecopy.application.use_case.dtos;

import java.util.List;

public final class CopyCommands {

    private CopyCommands() {
    }

    /**
     * Copia la planeación de una clase a otras clases del mismo profesor (otro grupo o el periodo siguiente).
     * {@code gradingConfiguration}: escala, pesos y nota mínima (si el destino ya tiene una, solo con
     * {@code overwriteConfiguration}). {@code activities}: actividades con su rúbrica. {@code exams}: exámenes con sus
     * preguntas. Nunca se copian notas, asistencia ni hojas de respuesta.
     */
    public record CopyTeachingPeriod(Long teacherId, Long sourceTeachingPeriodId, List<Long> targetTeachingPeriodIds,
                                     boolean gradingConfiguration, boolean overwriteConfiguration, boolean activities,
                                     boolean exams) {
    }
}
