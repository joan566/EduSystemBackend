package com.edusistem.core.exam.domain.inputports;

import com.edusistem.core.exam.application.use_case.dtos.ExamCommands;
import com.edusistem.core.exam.domain.vo.ExamVersionView;
import java.util.List;

public interface ManageExamVersionsUseCase {

    /** Reemplaza las versiones del examen; solo antes de leer hojas. */
    List<ExamVersionView> generate(ExamCommands.GenerateVersions command);

    /** Versiones con su clave; vacía si el examen tiene una sola versión. */
    List<ExamVersionView> list(Long teacherId, Long examId);

    /** Vuelve a una sola versión; solo antes de leer hojas. */
    void delete(Long teacherId, Long examId);
}
