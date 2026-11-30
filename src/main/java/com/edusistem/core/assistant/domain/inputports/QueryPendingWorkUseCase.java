package com.edusistem.core.assistant.domain.inputports;

import com.edusistem.core.assistant.domain.vo.PendingWork;

public interface QueryPendingWorkUseCase {

    /**
     * Pendientes del profesor a la fecha y hora actuales del colegio. {@code attendanceLookbackDays}: cuántos días hacia
     * atrás revisar la asistencia (1 = solo hoy); {@code closingWithinDays}: aviso de cierre de periodo.
     */
    PendingWork pending(Long teacherId, Integer attendanceLookbackDays, Integer closingWithinDays);
}
