package com.edusistem.core.gradebook.domain.inputports;

import com.edusistem.core.gradebook.application.use_case.dtos.GradebookCommands;
import com.edusistem.core.gradebook.domain.entity.StudentObservation;
import com.edusistem.core.gradebook.domain.vo.ObservationDraft;
import java.util.List;

public interface DraftObservationsUseCase {

    /** Borradores en el orden de la lista del grupo. */
    List<ObservationDraft> draft(GradebookCommands.DraftObservations command);

    /** Guarda las observaciones revisadas por el docente (todo o nada). */
    List<StudentObservation> saveAll(GradebookCommands.SaveObservations command);
}
