package com.edusistem.core.grading.domain.vo;

import java.math.BigDecimal;
import java.util.List;

/** {@code pendingEvaluations}: resultados provisionales incluidos en la nota (hojas en revisión o con lectura fallida). */
public record StudentPeriodGrade(Long studentId, String studentCode, String studentName,
                                 List<CategoryBreakdown> categories, BigDecimal periodGrade, int pendingEvaluations) {
}
