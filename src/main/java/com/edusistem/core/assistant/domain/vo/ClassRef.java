package com.edusistem.core.assistant.domain.vo;

/** Clase (teaching period) a la que pertenece un pendiente o una alerta, con los nombres para mostrarla. */
public record ClassRef(Long teachingPeriodId, String subjectName, String gradeName, String groupName) {

    /** "Matemáticas · 6 A". */
    public String label() {
        return subjectName + " · " + gradeName + " " + groupName;
    }
}
