package com.edusistem.core.activity.application.use_case.dtos;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public final class ActivityCommands {

    private ActivityCommands() {
    }

    public record Create(Long teacherId, Long teachingPeriodId, String name, String description,
                         LocalDateTime evaluationDate, BigDecimal maximumScore, String activityType) {
    }

    public record Update(Long teacherId, Long activityId, String name, String description,
                         LocalDateTime evaluationDate, BigDecimal maximumScore, String activityType) {
    }

    public record GradeInput(Long studentId, BigDecimal grade, String comment) {
    }

    public record RecordGrades(Long teacherId, Long activityId, List<GradeInput> grades) {
    }

    public enum BulkMode {
        /** {@code grade} para cada estudiante activo que aún no tiene nota (p. ej. 0 a quien no entregó). */
        FILL_MISSING,
        /** {@code grade} para los estudiantes de {@code studentIds}. */
        APPLY_TO_SELECTED,
        /** Notas pegadas desde una hoja de cálculo en {@code pasted} (ver PastedGradesParser). */
        PASTE
    }

    /** {@code comment} nulo conserva el comentario que ya tuviera cada nota. */
    public record BulkGrade(Long teacherId, Long activityId, BulkMode mode, BigDecimal grade, String comment,
                            List<Long> studentIds, String pasted) {
    }
}
