package com.edusistem.core.gradebook.domain.inputports;

import com.edusistem.core.gradebook.domain.vo.RubricCriterionDraft;
import java.util.List;

public interface DraftRubricUseCase {

    /**
     * Criterios de rúbrica propuestos por la IA para una actividad (pesos enteros que suman 100). No se guardan: el
     * docente los ajusta y los envía con {@code PUT /evaluations/{id}/rubric}.
     */
    List<RubricCriterionDraft> draft(Long teacherId, Long evaluationId, int criteriaCount, String instructions);
}
