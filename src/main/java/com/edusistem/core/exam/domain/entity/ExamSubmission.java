package com.edusistem.core.exam.domain.entity;

import com.edusistem.core.exam.domain.enums.ExamSubmissionStatus;
import com.edusistem.core.grading.domain.entity.GradingScale;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Este estudiante presentó este examen. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ExamSubmission {
    private Long id;
    private Long examId;
    private Long studentId;
    private String studentCode;
    private String detectedQrData;
    private String imagePath;
    private ExamSubmissionStatus status;
    /** Puntuación bruta (suma de puntos de respuestas correctas). */
    private BigDecimal score;
    /** Nota convertida a la escala de calificación (o la fijada a mano, si {@link #isGradeOverridden()}). */
    private BigDecimal finalGrade;
    /**
     * Puntuación equivalente a la nota final fijada a mano por el docente; nula si la nota sale de las respuestas.
     * Es lo que cuenta en el gradebook y en la nota del periodo, para que la corrección manual llegue a ellos.
     */
    private BigDecimal scoreOverride;
    private String statusDetail;
    /** Versión del examen que presentó (A, B...); nula si el examen no tiene versiones. */
    private String versionCode;
    private LocalDateTime submittedAt;
    private LocalDateTime processedAt;
    @Builder.Default
    private List<ExamAnswer> answers = new ArrayList<>();
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public boolean isGradeOverridden() {
        return scoreOverride != null;
    }

    /** Puntuación que cuenta para el gradebook: la fijada a mano o, si no hay, la de las respuestas. */
    public BigDecimal effectiveScore() {
        return scoreOverride != null ? scoreOverride : score;
    }

    /**
     * Fija la puntuación calculada de las respuestas. La nota final la sigue solo si el docente no la fijó a mano:
     * una corrección manual no se pierde al revisar respuestas (para volver a la automática, {@link #clearGradeOverride}).
     */
    public void applyScore(BigDecimal newScore, GradingScale scale, BigDecimal maximumScore) {
        this.score = newScore;
        if (scoreOverride == null) {
            this.finalGrade = scale.convert(newScore, maximumScore);
        }
    }

    /** Nota final fijada a mano; guarda su puntuación equivalente para que cuente igual en la nota del periodo. */
    public void overrideFinalGrade(BigDecimal grade, GradingScale scale, BigDecimal maximumScore) {
        this.finalGrade = grade.setScale(2, RoundingMode.HALF_UP);
        this.scoreOverride = scale.toFraction(grade).multiply(maximumScore).setScale(4, RoundingMode.HALF_UP);
    }

    /** Descarta la nota fijada a mano y vuelve a la calculada a partir de las respuestas. */
    public void clearGradeOverride(GradingScale scale, BigDecimal maximumScore) {
        this.scoreOverride = null;
        this.finalGrade = score == null ? null : scale.convert(score, maximumScore);
    }

    public boolean needsReview() {
        return answers.stream().anyMatch(ExamAnswer::needsReview);
    }

    /** PROCESSED, o REVIEW_REQUIRED (con cuántas respuestas faltan) si alguna respuesta necesita revisión manual. */
    public void refreshReviewStatus() {
        long pending = answers.stream().filter(ExamAnswer::needsReview).count();
        this.status = pending > 0 ? ExamSubmissionStatus.REVIEW_REQUIRED : ExamSubmissionStatus.PROCESSED;
        this.statusDetail = pending > 0 ? pending + " answer(s) require manual review" : null;
    }

    public void markFailed(String detail, LocalDateTime now) {
        this.status = ExamSubmissionStatus.FAILED;
        this.statusDetail = detail == null ? null : detail.substring(0, Math.min(detail.length(), 500));
        this.processedAt = now;
        this.score = null;
        this.finalGrade = null;
        this.scoreOverride = null;
        this.answers = new ArrayList<>();
    }
}
