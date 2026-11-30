package com.edusistem.core.coursecopy.presentation.dtos;

import com.edusistem.core.coursecopy.domain.vo.CopyResult;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

public final class CopyDtos {

    private CopyDtos() {
    }

    /** Lo que no se indique se copia: configuración, actividades (con rúbrica) y exámenes (con preguntas). */
    public record CopyRequest(@NotEmpty @Size(max = 20) List<Long> targetTeachingPeriodIds,
                              Boolean gradingConfiguration, Boolean overwriteConfiguration, Boolean activities,
                              Boolean exams) {
    }

    public record TargetResponse(Long teachingPeriodId, String label, String academicPeriodName,
                                 String configuration, int activitiesCopied, int rubricsCopied, int examsCopied,
                                 List<String> skipped, long dayShift) {

        static TargetResponse from(CopyResult.TargetResult r) {
            return new TargetResponse(r.teachingPeriodId(), r.label(), r.academicPeriodName(),
                    r.configuration().name(), r.activitiesCopied(), r.rubricsCopied(), r.examsCopied(), r.skipped(),
                    r.dayShift());
        }
    }

    public record CopyResponse(Long sourceTeachingPeriodId, List<TargetResponse> targets) {

        public static CopyResponse from(CopyResult r) {
            return new CopyResponse(r.sourceTeachingPeriodId(), r.targets().stream().map(TargetResponse::from).toList());
        }
    }
}
