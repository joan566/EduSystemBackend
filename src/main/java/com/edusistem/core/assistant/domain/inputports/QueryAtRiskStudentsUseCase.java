package com.edusistem.core.assistant.domain.inputports;

import com.edusistem.core.assistant.domain.vo.AtRiskReport;
import com.edusistem.core.assistant.domain.vo.RiskThresholds;

public interface QueryAtRiskStudentsUseCase {

    /**
     * Estudiantes en riesgo de una clase o, si {@code teachingPeriodId} es nulo, de todas las clases activas cuyo
     * periodo académico incluye hoy. Ordenados por severidad y nota proyectada.
     */
    AtRiskReport atRisk(Long teacherId, Long teachingPeriodId, RiskThresholds thresholds);
}
