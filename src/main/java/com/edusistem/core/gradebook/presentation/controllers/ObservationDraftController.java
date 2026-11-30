package com.edusistem.core.gradebook.presentation.controllers;

import com.edusistem.core.gradebook.application.use_case.dtos.GradebookCommands;
import com.edusistem.core.gradebook.domain.inputports.DraftObservationsUseCase;
import com.edusistem.core.gradebook.presentation.dtos.ObservationDraftDtos.DraftRequest;
import com.edusistem.core.gradebook.presentation.dtos.ObservationDraftDtos.DraftResponse;
import com.edusistem.core.gradebook.presentation.dtos.ObservationDraftDtos.SaveObservationsRequest;
import com.edusistem.core.gradebook.presentation.dtos.ObservationDraftDtos.SavedObservationResponse;
import com.edusistem.core.shared.infrastructure.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/teaching-periods/{teachingPeriodId}")
@Tag(name = "Observation drafts")
public class ObservationDraftController {

    private final DraftObservationsUseCase drafts;

    public ObservationDraftController(DraftObservationsUseCase drafts) {
        this.drafts = drafts;
    }

    @PostMapping("/observation-drafts")
    @Operation(summary = "Borradores de las observaciones del boletín a partir del desempeño de cada estudiante (no "
            + "se guardan). mode AUTO usa IA si está configurada, AI la exige y TEMPLATE redacta con plantillas sin "
            + "enviar datos fuera. A la IA no se le envían nombres, códigos ni comentarios del docente")
    public List<DraftResponse> draft(@AuthenticationPrincipal AuthenticatedUser user,
                                     @PathVariable Long teachingPeriodId,
                                     @Valid @RequestBody(required = false) DraftRequest request) {
        DraftRequest r = request != null ? request : new DraftRequest(null, null, null, null);
        return drafts.draft(new GradebookCommands.DraftObservations(user.id(), teachingPeriodId, r.studentIds(),
                r.mode(), Boolean.TRUE.equals(r.onlyMissing()), r.tone())).stream().map(DraftResponse::from).toList();
    }

    @PutMapping("/observations")
    @Operation(summary = "Guarda varias observaciones a la vez (p. ej. los borradores revisados); texto vacío borra "
            + "la observación. Todo o nada")
    public List<SavedObservationResponse> saveAll(@AuthenticationPrincipal AuthenticatedUser user,
                                                  @PathVariable Long teachingPeriodId,
                                                  @Valid @RequestBody SaveObservationsRequest request) {
        return drafts.saveAll(new GradebookCommands.SaveObservations(user.id(), teachingPeriodId,
                        request.observations().stream()
                                .map(o -> new GradebookCommands.ObservationInput(o.studentId(), o.text())).toList()))
                .stream().map(SavedObservationResponse::from).toList();
    }
}
