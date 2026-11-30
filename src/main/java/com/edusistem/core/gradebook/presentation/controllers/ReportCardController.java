package com.edusistem.core.gradebook.presentation.controllers;

import com.edusistem.core.gradebook.domain.inputports.GenerateReportCardUseCase;
import com.edusistem.core.gradebook.domain.vo.StoredFile;
import com.edusistem.core.shared.infrastructure.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.nio.charset.StandardCharsets;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/teaching-periods/{teachingPeriodId}")
@Tag(name = "Report cards")
public class ReportCardController {

    private final GenerateReportCardUseCase reportCards;

    public ReportCardController(GenerateReportCardUseCase reportCards) {
        this.reportCards = reportCards;
    }

    @GetMapping(value = "/students/{studentId}/report-card", produces = MediaType.APPLICATION_PDF_VALUE)
    @Operation(summary = "Boletín del periodo en PDF: nota, categorías, evaluaciones, asistencia y observación")
    public ResponseEntity<byte[]> student(@AuthenticationPrincipal AuthenticatedUser user,
                                          @PathVariable Long teachingPeriodId, @PathVariable Long studentId) {
        return pdf(reportCards.forStudent(user.id(), teachingPeriodId, studentId));
    }

    @GetMapping(value = "/report-cards", produces = MediaType.APPLICATION_PDF_VALUE)
    @Operation(summary = "Boletines de todo el grupo en un solo PDF (cada estudiante empieza en página nueva)")
    public ResponseEntity<byte[]> group(@AuthenticationPrincipal AuthenticatedUser user,
                                        @PathVariable Long teachingPeriodId) {
        return pdf(reportCards.forGroup(user.id(), teachingPeriodId));
    }

    private static ResponseEntity<byte[]> pdf(StoredFile file) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(file.fileName(), StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.APPLICATION_PDF)
                .body(file.content());
    }
}
