package com.edusistem.core.exam.presentation.controllers;

import com.edusistem.core.exam.application.use_case.dtos.ExamCommands;
import com.edusistem.core.exam.domain.inputports.GenerateQuestionsUseCase;
import com.edusistem.core.exam.presentation.dtos.ExamDtos.QuestionsPreviewResponse;
import com.edusistem.core.exam.presentation.dtos.ExamQualityDtos.QuestionDraftRequest;
import com.edusistem.core.shared.infrastructure.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/exams")
@Tag(name = "Exams")
public class QuestionDraftController {

    private final GenerateQuestionsUseCase questions;

    public QuestionDraftController(GenerateQuestionsUseCase questions) {
        this.questions = questions;
    }

    @PostMapping("/question-drafts")
    @Operation(summary = "Propone preguntas de selección múltiple con IA a partir de un tema y, opcionalmente, del "
            + "material de clase (sourceText). No se guardan: el docente las revisa y las envía con "
            + "PUT /exams/{id}/questions. 503 AI_NOT_CONFIGURED si el servidor no tiene IA")
    public QuestionsPreviewResponse draft(@AuthenticationPrincipal AuthenticatedUser user,
                                          @Valid @RequestBody QuestionDraftRequest request) {
        return QuestionsPreviewResponse.from(questions.generate(new ExamCommands.GenerateQuestions(user.id(),
                request.topic(), request.sourceText(), request.numberOfQuestions(),
                request.optionCount() == null ? 4 : request.optionCount(), request.gradeLevel(), request.subjectName(),
                request.difficulty())));
    }
}
