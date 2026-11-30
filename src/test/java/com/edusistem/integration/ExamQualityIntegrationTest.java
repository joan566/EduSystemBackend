package com.edusistem.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.edusistem.core.exam.domain.vo.AnswerSheetLayout;
import com.edusistem.support.IntegrationTest;
import com.edusistem.support.SheetImages;
import com.fasterxml.jackson.databind.JsonNode;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/** Versiones A/B del examen leídas por OMR, análisis de preguntas y anulación con recalificación. */
class ExamQualityIntegrationTest extends IntegrationTest {

    private static final float DPI = 200;
    private static final int N = 10;
    private static final AnswerSheetLayout LAYOUT = new AnswerSheetLayout(N, 4);
    private static final String CORRECT = "ABCDABCDAB";

    private List<Map<String, Object>> questions() {
        List<Map<String, Object>> list = new ArrayList<>();
        for (int i = 1; i <= N; i++) {
            list.add(Map.of("questionNumber", i, "statement", "Pregunta " + i,
                    "correctOption", String.valueOf(CORRECT.charAt(i - 1)),
                    "options", List.of(Map.of("letter", "A", "text", "Uno " + i), Map.of("letter", "B", "text", "Dos " + i),
                            Map.of("letter", "C", "text", "Tres " + i), Map.of("letter", "D", "text", "Cuatro " + i))));
        }
        return list;
    }

    /** Hoja del estudiante marcada según la clave impresa de su versión, salvo las posiciones impresas de {@code wrong}. */
    private BufferedImage sheet(Teacher t, long exam, Student s, List<String> printedKey, int... wrongPrinted) {
        MvcResult pdf = download(t, "/api/v1/exams/" + exam + "/answer-sheet/" + s.id() + "?includeQuestions=false");
        assertThat(pdf.getResponse().getStatus()).isEqualTo(200);
        BufferedImage image = SheetImages.render(pdf.getResponse().getContentAsByteArray(), 0, DPI);
        for (int p = 1; p <= N; p++) {
            int option = printedKey.get(p - 1).charAt(0) - 'A';
            for (int w : wrongPrinted) {
                if (w == p) {
                    option = (option + 1) % 4;
                }
            }
            SheetImages.mark(image, LAYOUT, DPI, p, option);
        }
        return image;
    }

    private List<String> key(JsonNode version) {
        List<String> key = new ArrayList<>();
        version.get("key").forEach(k -> key.add(k.get("correctOption").asText()));
        return key;
    }

    private JsonNode submit(Teacher t, long exam, BufferedImage image) {
        return parse(upload(t, "/api/v1/exams/" + exam + "/submissions", "image", "photo.jpg", "image/jpeg",
                SheetImages.jpeg(image), Map.of()), 201);
    }

    @Test
    void versionsAreGradedAgainstTheOriginalAndVoidingRescores() {
        Teacher t = newTeacher();
        Context c = newContext(t);
        List<Student> students = importStudents(t, c, 3);
        long exam = post(t, "/api/v1/exams", Map.of("teachingPeriodId", c.teachingPeriodId(), "name", "Parcial",
                "maximumScore", 5, "numberOfQuestions", N, "questions", questions()), 201).get("id").asLong();

        assertError(post(t, "/api/v1/exams/" + exam + "/versions", Map.of("count", 2, "shuffleQuestions", false,
                "shuffleOptions", false), 400), 400, "INVALID_VERSION_OPTIONS");
        JsonNode versions = post(t, "/api/v1/exams/" + exam + "/versions", Map.of("count", 2), 200);
        assertThat(versions).hasSize(2);
        assertThat(key(versions.get(0))).containsExactly("A", "B", "C", "D", "A", "B", "C", "D", "A", "B");
        JsonNode versionB = versions.get(1);
        assertThat(versionB.get("code").asText()).isEqualTo("B");
        assertThat(key(versionB)).isNotEqualTo(key(versions.get(0)));
        MvcResult bookletB = download(t, "/api/v1/exams/" + exam + "/question-booklet?versionCode=B");
        assertThat(bookletB.getResponse().getStatus()).isEqualTo(200);
        assertThat(bookletB.getResponse().getContentAsByteArray()).startsWith("%PDF".getBytes());

        // en el orden de la lista: 1.º → A, 2.º → B, 3.º → A
        JsonNode s0 = submit(t, exam, sheet(t, exam, students.get(0), key(versions.get(0))));
        JsonNode s1 = submit(t, exam, sheet(t, exam, students.get(1), key(versionB)));
        // el 3.º falla la pregunta 1 (original y A coinciden)
        JsonNode s2 = submit(t, exam, sheet(t, exam, students.get(2), key(versions.get(0)), 1));
        assertThat(s0.get("versionCode").asText()).isEqualTo("A");
        assertThat(s1.get("versionCode").asText()).isEqualTo("B");
        assertThat(s0.get("score").decimalValue()).isEqualByComparingTo("5");
        assertThat(s1.get("score").decimalValue()).isEqualByComparingTo("5");
        assertThat(s2.get("score").decimalValue()).isEqualByComparingTo("4.5");
        // las respuestas de la versión B quedan en la numeración y letras originales
        JsonNode firstAnswerOfB = s1.get("answers").get(0);
        assertThat(firstAnswerOfB.get("questionNumber").asInt()).isEqualTo(1);
        assertThat(firstAnswerOfB.get("selectedOption").asText()).isEqualTo("A");

        assertError(post(t, "/api/v1/exams/" + exam + "/versions", Map.of("count", 3), 409), 409, "EXAM_HAS_SUBMISSIONS");

        JsonNode analysis = get(t, "/api/v1/exams/" + exam + "/item-analysis", 200);
        assertThat(analysis.get("submissions").asInt()).isEqualTo(3);
        JsonNode q1 = analysis.get("questions").get(0);
        assertThat(q1.get("correct").asInt()).isEqualTo(2);
        assertThat(q1.get("optionCounts").get("B").asInt()).isEqualTo(1);
        assertThat(q1.get("mostChosenDistractor").asText()).isEqualTo("B");
        assertThat(analysis.get("questions").get(1).get("difficulty").decimalValue()).isEqualByComparingTo("1");

        // anular la pregunta 1: el 3.º recupera el punto
        JsonNode voided = put(t, "/api/v1/exams/" + exam + "/questions/1/key", Map.of("voided", true,
                "reason", "Enunciado ambiguo"), 200);
        assertThat(voided.get("rescored").asInt()).isEqualTo(3);
        assertThat(voided.get("gradesChanged").asInt()).isEqualTo(1);
        JsonNode after = get(t, "/api/v1/exams/" + exam + "/submissions/" + s2.get("id").asLong(), 200);
        assertThat(after.get("score").decimalValue()).isEqualByComparingTo("5");
        assertThat(get(t, "/api/v1/exams/" + exam, 200).get("questions").get(0).get("voided").asBoolean()).isTrue();

        // cambiar la clave de la pregunta 2 a C: solo el 3.º... nadie marcó C, todos pierden ese medio punto
        JsonNode rekey = put(t, "/api/v1/exams/" + exam + "/questions/2/key", Map.of("correctOption", "C"), 200);
        assertThat(rekey.get("gradesChanged").asInt()).isEqualTo(3);
        assertError(put(t, "/api/v1/exams/" + exam + "/questions/2/key", Map.of("correctOption", "F"), 400), 400,
                "INVALID_CORRECT_OPTION");
        assertError(put(newTeacher(), "/api/v1/exams/" + exam + "/questions/2/key", Map.of("voided", true), 404),
                404, "RESOURCE_NOT_FOUND");
        assertThat(jdbc.queryForObject("select count(*) from audit_logs where details like 'Q1: key A -> A, voided false -> true%'",
                Integer.class)).isEqualTo(1);
    }
}
