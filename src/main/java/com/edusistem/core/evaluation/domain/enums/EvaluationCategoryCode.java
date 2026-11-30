package com.edusistem.core.evaluation.domain.enums;

/** Códigos de las categorías sembradas en evaluation_categories; los tres tipos de evaluación los referencian. */
public enum EvaluationCategoryCode {
    EXAMS("Exámenes"), ACTIVITIES("Actividades"), ATTENDANCE("Asistencia");

    private final String label;

    EvaluationCategoryCode(String label) {
        this.label = label;
    }

    /** Nombre para mostrar al profesor o imprimir. */
    public String label() {
        return label;
    }

    /** Etiqueta en español del nombre guardado de una categoría; si no es una de las sembradas, el mismo nombre. */
    public static String labelOf(String categoryName) {
        for (EvaluationCategoryCode code : values()) {
            if (code.name().equals(categoryName)) {
                return code.label;
            }
        }
        return categoryName;
    }
}
