package com.edusistem.core.exam.presentation.dtos;

import com.edusistem.core.exam.domain.vo.ExamVersionView;
import com.edusistem.core.exam.domain.vo.ItemAnalysis;
import com.edusistem.core.exam.domain.vo.KeyChangeResult;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

public final class ExamQualityDtos {

    private ExamQualityDtos() {
    }

    public record QuestionStatsResponse(int questionNumber, String statement, String correctOption, boolean voided,
                                        BigDecimal points, int answered, int correct, BigDecimal difficulty,
                                        BigDecimal discrimination, Map<String, Integer> optionCounts, int blank,
                                        int multipleMarks, int pendingReview, String mostChosenDistractor,
                                        List<String> flags) {
    }

    public record ItemAnalysisResponse(Long examId, String examName, int submissions, BigDecimal averageScore,
                                       BigDecimal maximumScore, List<QuestionStatsResponse> questions) {

        public static ItemAnalysisResponse from(ItemAnalysis a) {
            return new ItemAnalysisResponse(a.examId(), a.examName(), a.submissions(), a.averageScore(),
                    a.maximumScore(), a.questions().stream().map(q -> new QuestionStatsResponse(q.questionNumber(),
                    q.statement(), q.correctOption(), q.voided(), q.points(), q.answered(), q.correct(),
                    q.difficulty(), q.discrimination(), q.optionCounts(), q.blank(), q.multipleMarks(),
                    q.pendingReview(), q.mostChosenDistractor(), q.flags().stream().map(Enum::name).toList())).toList());
        }
    }

    /** Lo que no se envíe se conserva. */
    public record ChangeKeyRequest(@Pattern(regexp = "[A-Fa-f]") String correctOption, Boolean voided,
                                   @Size(max = 500) String reason) {
    }

    public record KeyChangeResponse(int questionNumber, String correctOption, boolean voided, int rescored,
                                    int gradesChanged) {

        public static KeyChangeResponse from(KeyChangeResult r) {
            return new KeyChangeResponse(r.questionNumber(), r.correctOption(), r.voided(), r.rescored(),
                    r.gradesChanged());
        }
    }

    /** Borrador de preguntas con IA; ver POST /exams/question-drafts. */
    public record QuestionDraftRequest(@jakarta.validation.constraints.NotBlank @Size(max = 300) String topic,
                                       @Size(max = 20000) String sourceText, @Min(1) @Max(30) int numberOfQuestions,
                                       @Min(2) @Max(6) Integer optionCount, @Size(max = 50) String gradeLevel,
                                       @Size(max = 100) String subjectName,
                                       @Pattern(regexp = "(?i)BASIC|MIXED|ADVANCED") String difficulty) {
    }

    /** Por defecto se barajan preguntas y opciones. */
    public record GenerateVersionsRequest(@Min(2) @Max(4) int count, Boolean shuffleQuestions, Boolean shuffleOptions) {
    }

    public record KeyEntryResponse(int printedNumber, int originalNumber, String correctOption, boolean voided) {
    }

    public record VersionResponse(String code, List<KeyEntryResponse> key) {

        public static VersionResponse from(ExamVersionView v) {
            return new VersionResponse(v.code(), v.key().stream().map(k -> new KeyEntryResponse(k.printedNumber(),
                    k.originalNumber(), k.correctOption(), k.voided())).toList());
        }
    }
}
