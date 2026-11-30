package com.edusistem.core.assistant.presentation.controllers;

import com.edusistem.core.assistant.domain.inputports.QueryAtRiskStudentsUseCase;
import com.edusistem.core.assistant.domain.inputports.QueryPendingWorkUseCase;
import com.edusistem.core.assistant.domain.vo.RiskThresholds;
import com.edusistem.core.assistant.presentation.dtos.AssistantDtos.AtRiskResponse;
import com.edusistem.core.assistant.presentation.dtos.AssistantDtos.PendingWorkResponse;
import com.edusistem.core.shared.infrastructure.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.math.BigDecimal;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/assistant")
@Tag(name = "Assistant")
public class AssistantController {

    private final QueryPendingWorkUseCase pendingWork;
    private final QueryAtRiskStudentsUseCase atRisk;

    public AssistantController(QueryPendingWorkUseCase pendingWork, QueryAtRiskStudentsUseCase atRisk) {
        this.pendingWork = pendingWork;
        this.atRisk = atRisk;
    }

    @GetMapping("/pending")
    @Operation(summary = "Panel de pendientes: clases del horario ya dictadas sin asistencia, evaluaciones vencidas "
            + "con notas incompletas, hojas de examen por revisar y periodos que cierran pronto")
    public PendingWorkResponse pending(@AuthenticationPrincipal AuthenticatedUser user,
                                       @RequestParam(required = false) Integer attendanceLookbackDays,
                                       @RequestParam(required = false) Integer closingWithinDays) {
        return PendingWorkResponse.from(pendingWork.pending(user.id(), attendanceLookbackDays, closingWithinDays));
    }

    @GetMapping("/at-risk")
    @Operation(summary = "Alertas tempranas: estudiantes con nota proyectada bajo la mínima, inasistencias, "
            + "evaluaciones vencidas sin nota o caída frente al periodo anterior. Sin teachingPeriodId revisa las "
            + "clases cuyo periodo académico incluye hoy")
    public AtRiskResponse atRisk(@AuthenticationPrincipal AuthenticatedUser user,
                                 @RequestParam(required = false) Long teachingPeriodId,
                                 @RequestParam(required = false) Integer absences,
                                 @RequestParam(required = false) Integer missingEvaluations,
                                 @RequestParam(required = false) BigDecimal gradeDrop) {
        return AtRiskResponse.from(atRisk.atRisk(user.id(), teachingPeriodId,
                RiskThresholds.of(absences, missingEvaluations, gradeDrop)));
    }
}
