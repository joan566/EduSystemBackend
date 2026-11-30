package com.edusistem.core.exam.domain.inputports;

import com.edusistem.core.exam.application.use_case.dtos.ExamCommands;
import com.edusistem.core.exam.domain.vo.ItemAnalysis;
import com.edusistem.core.exam.domain.vo.KeyChangeResult;

public interface AnalyzeExamUseCase {

    ItemAnalysis analyze(Long teacherId, Long examId);

    /** Corrige la clave o anula una pregunta y recalifica todas las hojas (respeta las notas fijadas a mano). */
    KeyChangeResult changeKey(ExamCommands.ChangeQuestionKey command);
}
