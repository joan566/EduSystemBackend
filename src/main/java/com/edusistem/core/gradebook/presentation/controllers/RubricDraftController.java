package com.edusistem.core.gradebook.presentation.controllers;

import com.edusistem.core.gradebook.domain.inputports.DraftRubricUseCase;
import com.edusistem.core.shared.infrastructure.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/evaluations/{evaluationId}")
@Tag(name = "Rubric drafts")
public class RubricDraftController {

    private final DraftRubricUseCase drafts;

    public RubricDraftController(DraftRubricUseCase drafts) {
        this.drafts = drafts;
    }

    /** {@code criteriaCount} 4 por defecto; {@code instructions}: indicaciones opcionales del docente. */
    public record RubricDraftRequest(@Min(2) @Max(8) Integer criteriaCount, @Size(max = 1000) String instructions) {
    }

    public record CriterionDraftResponse(String name, BigDecimal weight, String description) {
    }

    @PostMapping("/rubric/draft")
    @Operation(summary = "Propone con IA los criterios de la rúbrica de una actividad (pesos enteros que suman 100). "
            + "No se guarda: el docente la ajusta y la envía con PUT /evaluations/{id}/rubric")
    public List<CriterionDraftResponse> draft(@AuthenticationPrincipal AuthenticatedUser user,
                                              @PathVariable Long evaluationId,
                                              @Valid @RequestBody(required = false) RubricDraftRequest request) {
        int count = request == null || request.criteriaCount() == null ? 4 : request.criteriaCount();
        return drafts.draft(user.id(), evaluationId, count, request == null ? null : request.instructions()).stream()
                .map(d -> new CriterionDraftResponse(d.name(), d.weight(), d.description())).toList();
    }
}
