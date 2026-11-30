package com.edusistem.core.gradebook.domain.inputports;

import com.edusistem.core.gradebook.domain.vo.StoredFile;

public interface GenerateReportCardUseCase {

    /** Boletín en PDF de un estudiante en la clase. */
    StoredFile forStudent(Long teacherId, Long teachingPeriodId, Long studentId);

    /** Un PDF con el boletín de cada estudiante activo del grupo, en el orden de la lista. */
    StoredFile forGroup(Long teacherId, Long teachingPeriodId);
}
