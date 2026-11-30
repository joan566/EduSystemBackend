package com.edusistem.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edusistem.core.activity.domain.service.PastedGradesParser;
import com.edusistem.core.assistant.domain.service.RiskAssessor;
import com.edusistem.core.exam.domain.entity.Exam;
import com.edusistem.core.exam.domain.entity.ExamQuestion;
import com.edusistem.core.exam.domain.entity.ExamQuestionOption;
import com.edusistem.core.exam.domain.entity.ExamVersion;
import com.edusistem.core.exam.domain.service.ExamVersionGenerator;
import com.edusistem.core.exam.domain.vo.QrPayload;
import com.edusistem.core.gradebook.domain.service.WeightNormalizer;
import com.edusistem.core.grading.domain.vo.EvaluationResult;
import com.edusistem.core.shared.domain.exceptions.BusinessRuleException;
import com.edusistem.core.shared.domain.exceptions.InvalidRequestException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Reglas puras de las funciones que reducen la carga del docente. */
class WorkloadDomainTest {

    @Test
    void pastedGradesSupportOneColumnTwoColumnsHeadersAndCommas() {
        var single = PastedGradesParser.parse("4,5\n\n3\n");
        assertThat(single.keyed()).isFalse();
        assertThat(single.lines()).hasSize(3);
        assertThat(single.lines().get(0).grade()).isEqualByComparingTo("4.5");
        assertThat(single.lines().get(1).grade()).isNull();

        var keyed = PastedGradesParser.parse("Código;Nota\r\nEST-1;4\r\nEST-2;\r\n");
        assertThat(keyed.keyed()).isTrue();
        assertThat(keyed.lines()).extracting(PastedGradesParser.Line::key).containsExactly("EST-1", "EST-2");
        assertThat(keyed.lines().get(1).grade()).isNull();

        assertThatThrownBy(() -> PastedGradesParser.parse("  ")).isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> PastedGradesParser.parse("EST-1\tcuatro")).isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("Line 1");
    }

    private static Exam exam(int questions, int options) {
        List<ExamQuestion> list = new ArrayList<>();
        for (int i = 1; i <= questions; i++) {
            List<ExamQuestionOption> opts = new ArrayList<>();
            for (int o = 0; o < options; o++) {
                opts.add(ExamQuestionOption.builder().optionLetter(String.valueOf((char) ('A' + o)))
                        .optionText("Q" + i + "-" + (char) ('A' + o)).build());
            }
            list.add(ExamQuestion.builder().id((long) i).questionNumber(i).statement("Q" + i).correctOption("B")
                    .points(BigDecimal.ONE).options(opts).build());
        }
        Exam exam = new Exam();
        exam.replaceQuestions(list);
        return exam;
    }

    @Test
    void versionsKeepAAsTheOriginalAndMapPrintedAnswersBack() {
        Exam exam = exam(8, 4);
        List<ExamVersion> versions = ExamVersionGenerator.generate(exam, 3, true, true, new Random(7));
        assertThat(versions).extracting(ExamVersion::getCode).containsExactly("A", "B", "C");
        assertThat(versions.get(0).isIdentity()).isTrue();
        Set<String> distinct = new HashSet<>();
        versions.forEach(v -> distinct.add(v.serializedQuestionOrder() + v.serializedOptionOrders()));
        assertThat(distinct).hasSize(3);

        ExamVersion b = versions.get(1);
        for (ExamQuestion printed : b.printedQuestions(exam)) {
            int p = printed.getQuestionNumber();
            int original = b.originalQuestion(p);
            // la opción impresa que es correcta corresponde a la B original de esa pregunta
            assertThat(b.originalLetter(p, printed.getCorrectOption())).isEqualTo("B");
            String printedText = printed.getOptions().stream()
                    .filter(o -> o.getOptionLetter().equals(printed.getCorrectOption())).findFirst().orElseThrow()
                    .getOptionText();
            assertThat(printedText).isEqualTo("Q" + original + "-B");
        }
        ExamVersion parsed = ExamVersion.builder().code("B")
                .questionOrder(ExamVersion.parseQuestionOrder(b.serializedQuestionOrder()))
                .optionOrders(ExamVersion.parseOptionOrders(b.serializedOptionOrders())).build();
        assertThat(parsed.originalQuestion(1)).isEqualTo(b.originalQuestion(1));

        assertThatThrownBy(() -> ExamVersionGenerator.generate(exam, 5, true, true, new Random()))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> ExamVersionGenerator.generate(exam, 2, false, false, new Random()))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void qrPayloadCarriesTheVersion() {
        QrPayload v2 = QrPayload.parse(QrPayload.encode(42, "EST|07", "C"));
        assertThat(v2.version()).isEqualTo("EDU2");
        assertThat(v2.versionCode()).isEqualTo("C");
        assertThat(v2.studentCode()).isEqualTo("EST|07");
        assertThat(QrPayload.encode(42, "EST-1", null)).isEqualTo(QrPayload.encode(42, "EST-1"));
        assertThat(QrPayload.parse(QrPayload.encode(42, "EST-1")).versionCode()).isNull();
        for (String bad : new String[]{"EDU2|1|c|X", "EDU2|1|AB|X", "EDU2|1|A|", "EDU2|x|A|X"}) {
            assertThatThrownBy(() -> QrPayload.parse(bad)).isInstanceOf(BusinessRuleException.class);
        }
    }

    @Test
    void projectionCountsOnlyDueOrGradedWorkAndRedistributesWeights() {
        long exams = 1;
        long activities = 2;
        long attendance = 3;
        List<EvaluationResult> results = List.of(
                new EvaluationResult(9L, 10L, activities, new BigDecimal("4"), new BigDecimal("5"), false),
                new EvaluationResult(9L, 11L, activities, null, new BigDecimal("5"), false), // vencida sin nota → 0
                new EvaluationResult(9L, 12L, activities, null, new BigDecimal("5"), false), // futura → no cuenta
                new EvaluationResult(9L, 20L, exams, null, new BigDecimal("5"), false, true), // hoja en revisión
                new EvaluationResult(9L, 30L, attendance, BigDecimal.ZERO, BigDecimal.ONE, false),
                new EvaluationResult(9L, 31L, attendance, BigDecimal.ONE, BigDecimal.ONE, false),
                new EvaluationResult(9L, 32L, attendance, null, BigDecimal.ONE, true));
        Set<Long> due = Set.of(10L, 11L, 20L, 30L, 31L, 32L);
        Map<Long, BigDecimal> weights = Map.of(exams, new BigDecimal("60"), activities, new BigDecimal("20"),
                attendance, new BigDecimal("20"));
        // actividades 4/10 = 0.4, asistencia 1/2 = 0.5, exámenes sin datos: (20×0.4 + 20×0.5) / 40 = 0.45
        assertThat(RiskAssessor.projectedFraction(weights, results, due)).isEqualByComparingTo("0.45");
        assertThat(RiskAssessor.absences(results, attendance)).isEqualTo(1);
        assertThat(RiskAssessor.attendanceSessions(results, attendance)).isEqualTo(2);
        assertThat(RiskAssessor.missingEvaluations(results, attendance, due)).containsExactly(11L);
        assertThat(RiskAssessor.projectedFraction(weights, List.of(), due)).isNull();
    }

    @Test
    void weightsAreNormalizedToPositiveIntegersSummingOneHundred() {
        assertThat(WeightNormalizer.toHundred(List.of(1, 1, 1))).extracting(BigDecimal::intValue)
                .containsExactly(34, 33, 33);
        assertThat(WeightNormalizer.toHundred(List.of(0, 0))).extracting(BigDecimal::intValue).containsExactly(50, 50);
        assertThat(WeightNormalizer.toHundred(List.of(99, 1, 0))).extracting(BigDecimal::intValue)
                .allMatch(w -> w >= 1).satisfies(ws -> assertThat(ws.stream().mapToInt(i -> i).sum()).isEqualTo(100));
    }
}
