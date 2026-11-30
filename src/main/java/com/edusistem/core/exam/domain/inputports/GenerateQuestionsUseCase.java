package com.edusistem.core.exam.domain.inputports;

import com.edusistem.core.exam.application.use_case.dtos.ExamCommands;
import java.util.List;

public interface GenerateQuestionsUseCase {

    /**
     * Preguntas de selección múltiple propuestas por la IA, ya validadas con las reglas del examen y sin guardar: el
     * docente las revisa y las guarda con {@code PUT /exams/{id}/questions}.
     */
    List<ExamCommands.QuestionInput> generate(ExamCommands.GenerateQuestions command);
}
