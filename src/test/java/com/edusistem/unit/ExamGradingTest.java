package com.edusistem.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edusistem.core.exam.domain.entity.ExamAnswer;
import com.edusistem.core.exam.domain.entity.ExamQuestion;
import com.edusistem.core.exam.domain.entity.ExamSubmission;
import com.edusistem.core.exam.domain.enums.AnswerDetectionStatus;
import com.edusistem.core.exam.domain.service.ExamScorer;
import com.edusistem.core.exam.domain.vo.OmrThresholds;
import com.edusistem.core.grading.domain.entity.GradingScale;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Nota fijada a mano, robustez del puntaje y validación de umbrales OMR. */
class ExamGradingTest {

    private static final GradingScale SCALE_0_5 = GradingScale.builder().name("0-5")
            .minimumValue(BigDecimal.ZERO).maximumValue(new BigDecimal("5")).build();
    private static final GradingScale SCALE_1_5 = GradingScale.builder().name("1-5")
            .minimumValue(BigDecimal.ONE).maximumValue(new BigDecimal("5")).build();
    private static final BigDecimal MAX = new BigDecimal("10");

    @Test
    void manualGradeIsKeptWhenTheScoreChangesAndCanBeReset() {
        ExamSubmission s = new ExamSubmission();
        s.applyScore(new BigDecimal("8"), SCALE_0_5, MAX);
        assertThat(s.getFinalGrade()).isEqualByComparingTo("4.00");
        assertThat(s.effectiveScore()).isEqualByComparingTo("8");

        s.overrideFinalGrade(new BigDecimal("5"), SCALE_0_5, MAX);
        assertThat(s.isGradeOverridden()).isTrue();
        assertThat(s.effectiveScore()).isEqualByComparingTo("10");     // 5/5 => puntuación equivalente 10/10

        s.applyScore(new BigDecimal("9"), SCALE_0_5, MAX);
        assertThat(s.getScore()).isEqualByComparingTo("9");
        assertThat(s.getFinalGrade()).isEqualByComparingTo("5.00");    // la nota manual no se pierde

        s.clearGradeOverride(SCALE_0_5, MAX);
        assertThat(s.isGradeOverridden()).isFalse();
        assertThat(s.getFinalGrade()).isEqualByComparingTo("4.50");
        assertThat(s.effectiveScore()).isEqualByComparingTo("9");
    }

    @Test
    void manualGradeOnAScaleWithANonZeroMinimumMapsBackToTheSameGrade() {
        ExamSubmission s = new ExamSubmission();
        s.applyScore(new BigDecimal("4"), SCALE_1_5, MAX);
        s.overrideFinalGrade(new BigDecimal("3.70"), SCALE_1_5, MAX);
        assertThat(s.effectiveScore()).isEqualByComparingTo("6.75");   // (3.7 - 1) / 4 × 10
        assertThat(SCALE_1_5.convert(s.effectiveScore(), MAX)).isEqualByComparingTo("3.70");
    }

    @Test
    void failingASubmissionDropsTheManualGrade() {
        ExamSubmission s = new ExamSubmission();
        s.applyScore(new BigDecimal("8"), SCALE_0_5, MAX);
        s.overrideFinalGrade(new BigDecimal("5"), SCALE_0_5, MAX);
        s.markFailed("unreadable", LocalDateTime.now());
        assertThat(s.isGradeOverridden()).isFalse();
        assertThat(s.effectiveScore()).isNull();
    }

    @Test
    void scaleFractionIsTheInverseOfTheConversion() {
        assertThat(SCALE_1_5.toFraction(new BigDecimal("3"))).isEqualByComparingTo("0.5");
        assertThat(SCALE_1_5.toFraction(BigDecimal.ONE)).isEqualByComparingTo("0");
        assertThat(SCALE_1_5.toFraction(new BigDecimal("5"))).isEqualByComparingTo("1");
    }

    @Test
    void scorerFailsClearlyOnInconsistentAnswers() {
        ExamQuestion q = ExamQuestion.builder().id(1L).questionNumber(1).correctOption("A").points(BigDecimal.ONE).build();
        ExamAnswer orphan = ExamAnswer.builder().questionId(99L).detectionStatus(AnswerDetectionStatus.MARKED)
                .selectedOption("A").build();
        assertThatThrownBy(() -> ExamScorer.score(List.of(q), List.of(orphan)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("question 99");

        ExamAnswer markedWithoutOption = ExamAnswer.builder().questionId(1L)
                .detectionStatus(AnswerDetectionStatus.MARKED).build();
        assertThatThrownBy(() -> ExamScorer.score(List.of(q), List.of(markedWithoutOption)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("no selected option");
    }

    @Test
    void incoherentOmrThresholdsAreRejected() {
        assertThatThrownBy(() -> new OmrThresholds(0.30, 0.40, 0.9)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new OmrThresholds(1.2, 0.2, 0.9)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new OmrThresholds(0.45, 0.2, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThat(OmrThresholds.defaults().markThreshold()).isEqualTo(0.45);
    }
}
