package com.edusistem.core.gradebook.presentation.dtos;

import com.edusistem.core.gradebook.application.use_case.dtos.GradebookCommands.DraftMode;
import com.edusistem.core.gradebook.domain.entity.StudentObservation;
import com.edusistem.core.gradebook.domain.vo.ObservationDraft;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import java.util.List;

public final class ObservationDraftDtos {

    private ObservationDraftDtos() {
    }

    /** Todo es opcional: sin {@code studentIds}, todo el grupo; {@code mode} AUTO; {@code tone} FORMAL. */
    public record DraftRequest(@Size(max = 60) List<Long> studentIds, DraftMode mode, Boolean onlyMissing,
                               @Pattern(regexp = "(?i)FORMAL|CLOSE") String tone) {
    }

    public record DraftResponse(Long studentId, String studentCode, String studentName, String text, String source,
                                String existingObservation, String warning) {

        public static DraftResponse from(ObservationDraft d) {
            return new DraftResponse(d.studentId(), d.studentCode(), d.studentName(), d.text(), d.source(),
                    d.existingObservation(), d.warning());
        }
    }

    public record ObservationItem(@NotNull Long studentId, @NotNull @Size(max = 1000) String text) {
    }

    public record SaveObservationsRequest(@NotEmpty @Size(max = 60) @Valid List<ObservationItem> observations) {
    }

    public record SavedObservationResponse(Long studentId, String text, LocalDateTime updatedAt) {

        public static SavedObservationResponse from(StudentObservation o) {
            return new SavedObservationResponse(o.getStudentId(), o.getText(), o.getUpdatedAt());
        }
    }
}
