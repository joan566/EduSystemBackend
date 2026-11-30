package com.edusistem.core.coursecopy.presentation.controllers;

import com.edusistem.core.coursecopy.application.use_case.dtos.CopyCommands;
import com.edusistem.core.coursecopy.domain.inputports.CopyTeachingPeriodUseCase;
import com.edusistem.core.coursecopy.presentation.dtos.CopyDtos.CopyRequest;
import com.edusistem.core.coursecopy.presentation.dtos.CopyDtos.CopyResponse;
import com.edusistem.core.shared.infrastructure.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/teaching-periods")
@Tag(name = "Course copy")
public class TeachingPeriodCopyController {

    private final CopyTeachingPeriodUseCase copy;

    public TeachingPeriodCopyController(CopyTeachingPeriodUseCase copy) {
        this.copy = copy;
    }

    @PostMapping("/{id}/copy")
    @Operation(summary = "Copia la planeación de la clase a otras clases propias (otro grupo o el periodo siguiente): "
            + "configuración de notas, actividades con rúbrica y exámenes con preguntas, corriendo las fechas al "
            + "nuevo periodo. No copia notas ni asistencia; las evaluaciones con el mismo nombre en el destino se "
            + "omiten, así que repetir la copia no duplica nada. Todo o nada")
    public CopyResponse copy(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long id,
                             @Valid @RequestBody CopyRequest request) {
        return CopyResponse.from(copy.copy(new CopyCommands.CopyTeachingPeriod(user.id(), id,
                request.targetTeachingPeriodIds(), !Boolean.FALSE.equals(request.gradingConfiguration()),
                Boolean.TRUE.equals(request.overwriteConfiguration()), !Boolean.FALSE.equals(request.activities()),
                !Boolean.FALSE.equals(request.exams()))));
    }
}
