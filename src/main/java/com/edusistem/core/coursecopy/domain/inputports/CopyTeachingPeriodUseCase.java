package com.edusistem.core.coursecopy.domain.inputports;

import com.edusistem.core.coursecopy.application.use_case.dtos.CopyCommands;
import com.edusistem.core.coursecopy.domain.vo.CopyResult;

public interface CopyTeachingPeriodUseCase {

    /** Copia todo o nada (una sola transacción); ver {@link CopyCommands.CopyTeachingPeriod}. */
    CopyResult copy(CopyCommands.CopyTeachingPeriod command);
}
