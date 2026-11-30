package com.edusistem.core.exam.presentation.controllers;

import com.edusistem.core.exam.application.use_case.dtos.ExamCommands;
import com.edusistem.core.exam.domain.inputports.AnalyzeExamUseCase;
import com.edusistem.core.exam.domain.inputports.ManageExamVersionsUseCase;
import com.edusistem.core.exam.presentation.dtos.ExamQualityDtos.ChangeKeyRequest;
import com.edusistem.core.exam.presentation.dtos.ExamQualityDtos.GenerateVersionsRequest;
import com.edusistem.core.exam.presentation.dtos.ExamQualityDtos.ItemAnalysisResponse;
import com.edusistem.core.exam.presentation.dtos.ExamQualityDtos.KeyChangeResponse;
import com.edusistem.core.exam.presentation.dtos.ExamQualityDtos.VersionResponse;
import com.edusistem.core.shared.infrastructure.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/exams/{examId}")
@Tag(name = "Exam quality")
public class ExamQualityController {

    private final AnalyzeExamUseCase analysis;
    private final ManageExamVersionsUseCase versions;

    public ExamQualityController(AnalyzeExamUseCase analysis, ManageExamVersionsUseCase versions) {
        this.analysis = analysis;
        this.versions = versions;
    }

    @GetMapping("/item-analysis")
    @Operation(summary = "Análisis de preguntas: cuántos acertaron, qué opción eligieron, discriminación y marcas "
            + "(muy difícil, muy fácil, discriminación negativa, posible clave equivocada)")
    public ItemAnalysisResponse itemAnalysis(@AuthenticationPrincipal AuthenticatedUser user,
                                             @PathVariable Long examId) {
        return ItemAnalysisResponse.from(analysis.analyze(user.id(), examId));
    }

    @PutMapping("/questions/{questionNumber}/key")
    @Operation(summary = "Corrige la respuesta correcta o anula la pregunta (suma a todos) y recalifica todas las hojas "
            + "ya leídas; las notas fijadas a mano se conservan. Queda en la auditoría")
    public KeyChangeResponse changeKey(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long examId,
                                       @PathVariable int questionNumber, @Valid @RequestBody ChangeKeyRequest request) {
        return KeyChangeResponse.from(analysis.changeKey(new ExamCommands.ChangeQuestionKey(user.id(), examId,
                questionNumber, request.correctOption(), request.voided(), request.reason())));
    }

    @PostMapping("/versions")
    @Operation(summary = "Crea versiones A-D del examen barajando preguntas y/u opciones. Las hojas del grupo alternan "
            + "versiones en el orden de la lista y el QR indica la versión, así que la calificación es automática. "
            + "Solo antes de leer hojas")
    public List<VersionResponse> generateVersions(@AuthenticationPrincipal AuthenticatedUser user,
                                                  @PathVariable Long examId,
                                                  @Valid @RequestBody GenerateVersionsRequest request) {
        return versions.generate(new ExamCommands.GenerateVersions(user.id(), examId, request.count(),
                        !Boolean.FALSE.equals(request.shuffleQuestions()), !Boolean.FALSE.equals(request.shuffleOptions())))
                .stream().map(VersionResponse::from).toList();
    }

    @GetMapping("/versions")
    @Operation(summary = "Versiones del examen con su clave en el orden impreso (vacía si tiene una sola versión)")
    public List<VersionResponse> listVersions(@AuthenticationPrincipal AuthenticatedUser user,
                                              @PathVariable Long examId) {
        return versions.list(user.id(), examId).stream().map(VersionResponse::from).toList();
    }

    @DeleteMapping("/versions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Vuelve a una sola versión; solo antes de leer hojas")
    public void deleteVersions(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long examId) {
        versions.delete(user.id(), examId);
    }
}
