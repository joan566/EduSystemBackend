package com.edusistem.core.gradebook.domain.vo;

import java.math.BigDecimal;

/** Criterio propuesto para una rúbrica; {@code description} orienta al docente y no se guarda. */
public record RubricCriterionDraft(String name, BigDecimal weight, String description) {
}
