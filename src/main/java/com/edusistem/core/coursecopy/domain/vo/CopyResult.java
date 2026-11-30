package com.edusistem.core.coursecopy.domain.vo;

import java.util.List;

/**
 * Lo que se copió a cada clase destino. {@code configuration}: COPIED, KEPT_EXISTING (el destino ya tenía una y no se
 * pidió sobrescribir) o NOT_REQUESTED. {@code skipped}: evaluaciones que no se copiaron porque el destino ya tenía
 * una del mismo tipo con el mismo nombre (copiar dos veces no duplica). {@code dayShift}: días que se movieron las
 * fechas (diferencia entre el inicio de los dos periodos académicos).
 */
public record CopyResult(Long sourceTeachingPeriodId, List<TargetResult> targets) {

    public enum ConfigurationOutcome { COPIED, KEPT_EXISTING, NOT_IN_SOURCE, NOT_REQUESTED }

    public record TargetResult(Long teachingPeriodId, String label, String academicPeriodName,
                               ConfigurationOutcome configuration, int activitiesCopied, int rubricsCopied,
                               int examsCopied, List<String> skipped, long dayShift) {
    }
}
