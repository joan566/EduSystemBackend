package com.edusistem.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.edusistem.support.IntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Copia de la planeación de una clase a otro grupo y al periodo siguiente. */
class CourseCopyIntegrationTest extends IntegrationTest {

    private List<Map<String, Object>> questions(int n) {
        List<Map<String, Object>> list = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            list.add(Map.of("questionNumber", i, "statement", "Pregunta " + i, "correctOption", "B",
                    "options", List.of(Map.of("letter", "A", "text", "Uno"), Map.of("letter", "B", "text", "Dos"),
                            Map.of("letter", "C", "text", "Tres"))));
        }
        return list;
    }

    /** Clase del mismo grupo y asignatura en un periodo académico que empieza 90 días después. */
    private long nextPeriodClass(Teacher t, Context c) {
        long period = post(t, "/api/v1/academic-periods", Map.of("name", unique("P2"), "startDate", YEAR + "-04-15",
                "endDate", YEAR + "-06-30"), 201).get("id").asLong();
        return post(t, "/api/v1/teaching-periods", Map.of("teachingAssignmentId", c.assignmentId(),
                "academicPeriodId", period), 201).get("id").asLong();
    }

    @Test
    void copiesConfigurationActivitiesRubricsAndExamsWithoutDuplicating() {
        Teacher t = newTeacher();
        Context source = newContext(t);
        Context otherGroup = newContext(t);
        long nextPeriod = nextPeriodClass(t, source);

        JsonNode taller = post(t, "/api/v1/activities", Map.of("teachingPeriodId", source.teachingPeriodId(),
                "name", "Taller 1", "maximumScore", 5, "activityType", "Taller", "description", "Lectura",
                "evaluationDate", YEAR + "-02-01T08:00:00"), 201);
        put(t, "/api/v1/evaluations/" + taller.get("evaluationId").asLong() + "/rubric", Map.of("criteria", List.of(
                Map.of("name", "Contenido", "weight", 70), Map.of("name", "Forma", "weight", 30))), 200);
        post(t, "/api/v1/exams", Map.of("teachingPeriodId", source.teachingPeriodId(), "name", "Parcial",
                "maximumScore", 6, "numberOfQuestions", 3, "questions", questions(3)), 201);
        // en el periodo siguiente ya no hay configuración; en el otro grupo hay una distinta que se conserva
        jdbc.update("delete from grading_weights where grading_configuration_id in (select id from grading_configurations"
                + " where teaching_period_id = ?)", nextPeriod);
        jdbc.update("delete from grading_configurations where teaching_period_id = ?", nextPeriod);
        put(t, "/api/v1/teaching-periods/" + source.teachingPeriodId() + "/grading-configuration", Map.of(
                "gradingScaleId", scaleId("Colombian 0-5"), "passingGrade", 3, "weights", List.of(
                        Map.of("evaluationCategoryId", categoryId("EXAMS"), "weight", 50),
                        Map.of("evaluationCategoryId", categoryId("ACTIVITIES"), "weight", 30),
                        Map.of("evaluationCategoryId", categoryId("ATTENDANCE"), "weight", 20))), 200);

        String url = "/api/v1/teaching-periods/" + source.teachingPeriodId() + "/copy";
        JsonNode result = post(t, url, Map.of("targetTeachingPeriodIds",
                List.of(otherGroup.teachingPeriodId(), nextPeriod)), 200);
        JsonNode toGroup = result.get("targets").get(0);
        JsonNode toNext = result.get("targets").get(1);
        assertThat(toGroup.get("configuration").asText()).isEqualTo("KEPT_EXISTING");
        assertThat(toGroup.get("activitiesCopied").asInt()).isEqualTo(1);
        assertThat(toGroup.get("rubricsCopied").asInt()).isEqualTo(1);
        assertThat(toGroup.get("examsCopied").asInt()).isEqualTo(1);
        assertThat(toGroup.get("dayShift").asLong()).isZero();
        assertThat(toNext.get("configuration").asText()).isEqualTo("COPIED");
        assertThat(toNext.get("dayShift").asLong()).isEqualTo(90);

        JsonNode config = get(t, "/api/v1/teaching-periods/" + nextPeriod + "/grading-configuration", 200);
        assertThat(config.get("passingGrade").decimalValue()).isEqualByComparingTo("3");
        JsonNode copiedActivity = get(t, "/api/v1/activities?teachingPeriodId=" + nextPeriod, 200).get("content").get(0);
        assertThat(copiedActivity.get("name").asText()).isEqualTo("Taller 1");
        assertThat(copiedActivity.get("activityType").asText()).isEqualTo("Taller");
        assertThat(copiedActivity.get("evaluationDate").asText()).startsWith(YEAR + "-05-02");
        JsonNode rubric = get(t, "/api/v1/evaluations/" + copiedActivity.get("evaluationId").asLong() + "/rubric", 200);
        assertThat(rubric).hasSize(2);
        assertThat(rubric.get(0).get("name").asText()).isEqualTo("Contenido");
        JsonNode copiedExam = get(t, "/api/v1/exams?teachingPeriodId=" + nextPeriod, 200).get("content").get(0);
        JsonNode exam = get(t, "/api/v1/exams/" + copiedExam.get("id").asLong(), 200);
        assertThat(exam.get("questions")).hasSize(3);
        assertThat(exam.get("questions").get(0).get("correctOption").asText()).isEqualTo("B");
        assertThat(exam.get("maximumScore").decimalValue()).isEqualByComparingTo("6");

        // repetir no duplica; con overwriteConfiguration el otro grupo toma la configuración
        JsonNode again = post(t, url, Map.of("targetTeachingPeriodIds", List.of(otherGroup.teachingPeriodId()),
                "overwriteConfiguration", true), 200).get("targets").get(0);
        assertThat(again.get("activitiesCopied").asInt()).isZero();
        assertThat(again.get("skipped")).hasSize(2);
        assertThat(again.get("configuration").asText()).isEqualTo("COPIED");
        assertThat(get(t, "/api/v1/activities?teachingPeriodId=" + otherGroup.teachingPeriodId(), 200)
                .get("totalElements").asInt()).isEqualTo(1);

        assertError(post(t, url, Map.of("targetTeachingPeriodIds", List.of(source.teachingPeriodId())), 400),
                400, "INVALID_TARGETS");
        Teacher stranger = newTeacher();
        Context foreign = newContext(stranger);
        assertError(post(t, url, Map.of("targetTeachingPeriodIds", List.of(foreign.teachingPeriodId())), 404),
                404, "RESOURCE_NOT_FOUND");
        assertError(post(t, url, Map.of("targetTeachingPeriodIds", List.of(nextPeriod), "gradingConfiguration", false,
                "activities", false, "exams", false), 400), 400, "NOTHING_TO_COPY");
    }
}
