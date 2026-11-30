package com.edusistem.core.exam.domain.service;

import com.edusistem.core.exam.domain.entity.Exam;
import com.edusistem.core.exam.domain.entity.ExamAnswer;
import com.edusistem.core.exam.domain.entity.ExamQuestion;
import com.edusistem.core.exam.domain.entity.ExamQuestionOption;
import com.edusistem.core.exam.domain.entity.ExamSubmission;
import com.edusistem.core.exam.domain.enums.AnswerDetectionStatus;
import com.edusistem.core.exam.domain.vo.ItemAnalysis;
import com.edusistem.core.exam.domain.vo.ItemAnalysis.Flag;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Estadística clásica de ítems (dificultad, discriminación, distractores) sobre las hojas ya leídas. */
public final class ItemAnalyzer {

    /** Con menos hojas las marcas de dificultad y clave dudosa serían ruido. */
    static final int MIN_FOR_FLAGS = 5;
    static final int MIN_FOR_DISCRIMINATION = 4;
    private static final BigDecimal HARD = new BigDecimal("0.30");
    private static final BigDecimal EASY = new BigDecimal("0.90");
    private static final BigDecimal GROUP_SHARE = new BigDecimal("0.27");

    private ItemAnalyzer() {
    }

    public static ItemAnalysis analyze(Exam exam, String examName, BigDecimal maximumScore,
                                       List<ExamSubmission> submissions) {
        List<ExamSubmission> read = submissions.stream().filter(s -> !s.getAnswers().isEmpty() && s.getScore() != null)
                .sorted(Comparator.comparing(ExamSubmission::effectiveScore, Comparator.nullsFirst(Comparator.naturalOrder()))
                        .reversed())
                .toList();
        int n = read.size();
        int groupSize = n < MIN_FOR_DISCRIMINATION ? 0
                : Math.max(1, GROUP_SHARE.multiply(BigDecimal.valueOf(n)).setScale(0, RoundingMode.HALF_UP).intValue());
        List<ExamSubmission> upper = read.subList(0, groupSize);
        List<ExamSubmission> lower = read.subList(n - groupSize, n);

        List<ItemAnalysis.QuestionStats> stats = new ArrayList<>();
        for (ExamQuestion q : exam.getQuestions()) {
            Map<String, Integer> counts = new LinkedHashMap<>();
            for (ExamQuestionOption o : q.getOptions()) {
                counts.put(o.getOptionLetter(), 0);
            }
            int blank = 0;
            int multiple = 0;
            int review = 0;
            int correct = 0;
            for (ExamSubmission s : read) {
                ExamAnswer a = answerTo(s, q);
                if (a == null) {
                    continue;
                }
                AnswerDetectionStatus status = a.getDetectionStatus();
                if (status == AnswerDetectionStatus.MULTIPLE_MARK) {
                    multiple++;
                } else if (status == AnswerDetectionStatus.REVIEW_REQUIRED) {
                    review++;
                } else if (a.getSelectedOption() == null) {
                    blank++;
                } else {
                    counts.merge(a.getSelectedOption(), 1, Integer::sum);
                    if (a.getSelectedOption().equals(q.getCorrectOption())) {
                        correct++;
                    }
                }
            }
            String distractor = counts.entrySet().stream().filter(e -> !e.getKey().equals(q.getCorrectOption()))
                    .filter(e -> e.getValue() > 0).max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
            BigDecimal difficulty = n == 0 ? null : ratio(correct, n);
            BigDecimal discrimination = groupSize == 0 ? null
                    : rate(upper, q, q.getCorrectOption()).subtract(rate(lower, q, q.getCorrectOption()))
                    .setScale(2, RoundingMode.HALF_UP);

            List<Flag> flags = new ArrayList<>();
            if (q.isVoided()) {
                flags.add(Flag.VOIDED);
            } else if (n >= MIN_FOR_FLAGS) {
                if (difficulty.compareTo(HARD) < 0) {
                    flags.add(Flag.TOO_HARD);
                }
                if (difficulty.compareTo(EASY) > 0) {
                    flags.add(Flag.TOO_EASY);
                }
                if (discrimination != null && discrimination.signum() < 0) {
                    flags.add(Flag.NEGATIVE_DISCRIMINATION);
                }
                if (distractor != null && counts.get(distractor) > correct
                        && rate(upper, q, distractor).compareTo(rate(upper, q, q.getCorrectOption())) > 0) {
                    flags.add(Flag.POSSIBLE_WRONG_KEY);
                }
            }
            stats.add(new ItemAnalysis.QuestionStats(q.getQuestionNumber(), q.getStatement(), q.getCorrectOption(),
                    q.isVoided(), q.getPoints(), n, correct, difficulty, discrimination, counts, blank, multiple, review,
                    distractor, flags));
        }
        BigDecimal average = n == 0 ? null : read.stream().map(ExamSubmission::effectiveScore).filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add).divide(BigDecimal.valueOf(n), 2, RoundingMode.HALF_UP);
        return new ItemAnalysis(exam.getId(), examName, n, average, maximumScore, stats);
    }

    private static ExamAnswer answerTo(ExamSubmission s, ExamQuestion q) {
        return s.getAnswers().stream().filter(a -> a.getQuestionId().equals(q.getId())).findFirst().orElse(null);
    }

    /** Fracción del grupo que eligió {@code option} en la pregunta. */
    private static BigDecimal rate(List<ExamSubmission> group, ExamQuestion q, String option) {
        if (group.isEmpty()) {
            return BigDecimal.ZERO;
        }
        long chose = group.stream().map(s -> answerTo(s, q))
                .filter(a -> a != null && option.equals(a.getSelectedOption())
                        && (a.getDetectionStatus() == AnswerDetectionStatus.MARKED
                        || a.getDetectionStatus() == AnswerDetectionStatus.MANUAL))
                .count();
        return BigDecimal.valueOf(chose).divide(BigDecimal.valueOf(group.size()), MathContext.DECIMAL64);
    }

    private static BigDecimal ratio(int part, int total) {
        return BigDecimal.valueOf(part).divide(BigDecimal.valueOf(total), 2, RoundingMode.HALF_UP);
    }
}
