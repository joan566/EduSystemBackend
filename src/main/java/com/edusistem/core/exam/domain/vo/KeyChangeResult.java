package com.edusistem.core.exam.domain.vo;

/** Resultado de corregir la clave o anular una pregunta: cuántas hojas se recalificaron y a cuántas les cambió la nota. */
public record KeyChangeResult(int questionNumber, String correctOption, boolean voided, int rescored,
                              int gradesChanged) {
}
