package com.edusistem.core.exam.domain.vo;

/** Fracción de relleno (0..1), compensada por la tinta impresa de cada pregunta, para cada burbuja. */
public record BubbleReading(double[][] fillRatios) {
}
