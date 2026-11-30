package com.edusistem.core.exam.domain.vo;

/**
 * Umbrales de decisión configurables. Se validan al crearse para que una configuración incoherente falle al arrancar
 * y no califique hojas con reglas absurdas.
 * @param markThreshold fracción de relleno a partir de la cual una burbuja se considera marcada
 * @param ambiguityThreshold por encima de esto (y por debajo de markThreshold) la burbuja es dudosa
 * @param reviewConfidence confianza mínima para aceptar automáticamente una respuesta
 */
public record OmrThresholds(double markThreshold, double ambiguityThreshold, double reviewConfidence) {

    public OmrThresholds {
        if (!(ambiguityThreshold > 0 && ambiguityThreshold < markThreshold && markThreshold < 1)) {
            throw new IllegalArgumentException("OMR thresholds must satisfy 0 < ambiguity-threshold (" + ambiguityThreshold
                    + ") < mark-threshold (" + markThreshold + ") < 1");
        }
        if (!(reviewConfidence > 0 && reviewConfidence <= 1)) {
            throw new IllegalArgumentException("OMR review-confidence-threshold must be in (0, 1], got " + reviewConfidence);
        }
    }

    public static OmrThresholds defaults() {
        return new OmrThresholds(0.45, 0.20, 0.90);
    }
}
