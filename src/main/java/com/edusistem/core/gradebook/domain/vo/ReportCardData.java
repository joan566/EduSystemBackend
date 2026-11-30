package com.edusistem.core.gradebook.domain.vo;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Lo que se imprime en el boletín de un estudiante en una clase. {@code periodGrade}, {@code passing} y las
 * categorías son nulos o vacíos si la clase no tiene la configuración completa.
 */
public record ReportCardData(String subjectName, String groupName, String academicPeriodName, LocalDate periodStart,
                             LocalDate periodEnd, String studentName, String studentCode, String scaleLabel,
                             BigDecimal passingGrade, BigDecimal periodGrade, Boolean passing,
                             List<Category> categories, List<Evaluation> evaluations, Attendance attendance,
                             String observation, LocalDateTime generatedAt) {

    public record Category(String name, BigDecimal weight, BigDecimal grade) {
    }

    /** {@code earned} nulo = sin nota; {@code pending} = resultado provisional (hoja de examen en revisión). */
    public record Evaluation(LocalDateTime date, String name, String categoryName, BigDecimal earned,
                             BigDecimal maximumScore, String comment, boolean pending) {
    }

    /** {@code notCounted}: sesiones con excusa o sin registro. */
    public record Attendance(int sessions, int present, int absent, int notCounted) {
    }
}
