package com.edusistem.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edusistem.core.exam.application.use_case.service.QuestionGenerationService.GeneratedQuestion;
import com.edusistem.core.exam.application.use_case.service.QuestionGenerationService.GeneratedQuestions;
import com.edusistem.core.gradebook.application.use_case.service.ObservationDraftService.ObservationAnswer;
import com.edusistem.core.gradebook.application.use_case.service.RubricDraftService.Criterion;
import com.edusistem.core.gradebook.application.use_case.service.RubricDraftService.RubricAnswer;
import com.edusistem.core.shared.domain.exceptions.ServiceUnavailableException;
import com.edusistem.core.shared.domain.outputports.TextGenerationPort;
import com.edusistem.support.IntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Borradores de observaciones (IA y plantillas), preguntas y rúbricas, con la IA simulada. */
class AiAssistantIntegrationTest extends IntegrationTest {

    @MockitoBean
    private TextGenerationPort ai;

    @BeforeEach
    void resetAi() {
        reset(ai);
    }

    private record Scenario(Teacher teacher, Context context, List<Student> students) {
    }

    private Scenario scenario() {
        Teacher t = newTeacher();
        Context c = newContext(t);
        List<Student> students = importStudents(t, c, 2);
        long taller = post(t, "/api/v1/activities", Map.of("teachingPeriodId", c.teachingPeriodId(), "name", "Ensayo",
                "maximumScore", 5, "evaluationDate", YEAR + "-02-01T08:00:00"), 201).get("id").asLong();
        put(t, "/api/v1/activities/" + taller + "/grades", Map.of("grades", List.of(
                Map.of("studentId", students.get(0).id(), "grade", 5, "comment", "Nombre1 escribió muy bien"),
                Map.of("studentId", students.get(1).id(), "grade", 1))), 200);
        return new Scenario(t, c, students);
    }

    private String draftsUrl(Scenario s) {
        return "/api/v1/teaching-periods/" + s.context().teachingPeriodId() + "/observation-drafts";
    }

    @Test
    void templateDraftsNeedNoAiAndCanBeSavedInBulk() {
        Scenario s = scenario();
        when(ai.isAvailable()).thenReturn(false);
        JsonNode drafts = post(s.teacher(), draftsUrl(s), Map.of(), 200);
        assertThat(drafts).hasSize(2);
        JsonNode best = drafts.get(0);
        assertThat(best.get("source").asText()).isEqualTo("TEMPLATE");
        assertThat(best.get("text").asText()).startsWith("Nombre1").contains("Ensayo");
        assertThat(drafts.get(1).get("text").asText()).contains("dificultades");

        assertError(post(s.teacher(), draftsUrl(s), Map.of("mode", "AI"), 503), 503, "AI_NOT_CONFIGURED");

        List<Map<String, Object>> toSave = new ArrayList<>();
        drafts.forEach(d -> toSave.add(Map.of("studentId", d.get("studentId").asLong(), "text", d.get("text").asText())));
        JsonNode saved = put(s.teacher(), "/api/v1/teaching-periods/" + s.context().teachingPeriodId() + "/observations",
                Map.of("observations", toSave), 200);
        assertThat(saved).hasSize(2);
        // con onlyMissing ya no queda nadie
        assertThat(post(s.teacher(), draftsUrl(s), Map.of("onlyMissing", true), 200)).isEmpty();
        JsonNode again = post(s.teacher(), draftsUrl(s), Map.of(), 200);
        assertThat(again.get(0).get("existingObservation").asText()).isEqualTo(best.get("text").asText());
    }

    @Test
    void aiDraftsGetNoPersonalDataAndFallBackPerStudent() {
        Scenario s = scenario();
        when(ai.isAvailable()).thenReturn(true);
        when(ai.generate(any(), eq(ObservationAnswer.class)))
                .thenReturn(new ObservationAnswer("[NOMBRE] mostró un gran avance en el periodo."))
                .thenThrow(new ServiceUnavailableException("AI_UNAVAILABLE", "down"));

        JsonNode drafts = post(s.teacher(), draftsUrl(s), Map.of("tone", "CLOSE"), 200);
        List<String> sources = new ArrayList<>();
        drafts.forEach(d -> sources.add(d.get("source").asText()));
        assertThat(sources).containsExactlyInAnyOrder("AI", "TEMPLATE");
        for (JsonNode d : drafts) {
            if (d.get("source").asText().equals("AI")) {
                assertThat(d.get("text").asText()).isEqualTo(d.get("studentName").asText().split(" ")[1]
                        + " mostró un gran avance en el periodo.");
            } else {
                assertThat(d.get("warning").asText()).isEqualTo("AI_UNAVAILABLE");
            }
        }

        ArgumentCaptor<TextGenerationPort.Request> sent = ArgumentCaptor.forClass(TextGenerationPort.Request.class);
        verify(ai, atLeastOnce()).generate(sent.capture(), eq(ObservationAnswer.class));
        for (TextGenerationPort.Request request : sent.getAllValues()) {
            String everything = request.system() + request.user();
            for (Student student : s.students()) {
                assertThat(everything).doesNotContain(student.code()).doesNotContain(student.identification());
            }
            assertThat(everything).doesNotContain("Nombre1").doesNotContain("Apellido1").doesNotContain("escribió muy bien");
            assertThat(request.user()).contains("Ensayo").contains("cercano");
        }
    }

    @Test
    void questionDraftsAreValidatedAndShuffled() {
        Teacher t = newTeacher();
        when(ai.isAvailable()).thenReturn(true);
        List<GeneratedQuestion> generated = new ArrayList<>();
        for (int i = 1; i <= 6; i++) {
            generated.add(new GeneratedQuestion("¿Pregunta " + i + "?", List.of("Correcta " + i, "Mal 1", "Mal 2", "Mal 3"), 0));
        }
        generated.add(new GeneratedQuestion("Mal formada", List.of("solo una"), 0)); // se descarta
        when(ai.generate(any(), eq(GeneratedQuestions.class))).thenReturn(new GeneratedQuestions(generated));

        JsonNode preview = post(t, "/api/v1/exams/question-drafts", Map.of("topic", "Fotosíntesis",
                "numberOfQuestions", 6, "gradeLevel", "7°", "sourceText", "La fotosíntesis convierte la luz..."), 200);
        assertThat(preview.get("numberOfQuestions").asInt()).isEqualTo(6);
        assertThat(preview.get("optionCount").asInt()).isEqualTo(4);
        for (JsonNode q : preview.get("questions")) {
            String key = q.get("correctOption").asText();
            JsonNode correct = null;
            for (JsonNode o : q.get("options")) {
                if (o.get("letter").asText().equals(key)) {
                    correct = o;
                }
            }
            assertThat(correct.get("text").asText()).startsWith("Correcta");
        }

        ArgumentCaptor<TextGenerationPort.Request> sent = ArgumentCaptor.forClass(TextGenerationPort.Request.class);
        verify(ai).generate(sent.capture(), eq(GeneratedQuestions.class));
        assertThat(sent.getValue().user()).contains("Fotosíntesis", "7°", "<material>");

        assertError(post(t, "/api/v1/exams/question-drafts", Map.of("topic", "", "numberOfQuestions", 3), 400),
                400, "INVALID_REQUEST");
    }

    @Test
    void rubricDraftsAreNormalizedToOneHundred() {
        Scenario s = scenario();
        when(ai.isAvailable()).thenReturn(true);
        when(ai.generate(any(), eq(RubricAnswer.class))).thenReturn(new RubricAnswer(List.of(
                new Criterion("Argumentación", 50, "Defiende su tesis con evidencias"),
                new Criterion("Coherencia", 30, "Ideas conectadas"),
                new Criterion("Ortografía", 30, "Sin errores"))));
        long evaluation = get(s.teacher(), "/api/v1/activities?teachingPeriodId=" + s.context().teachingPeriodId(), 200)
                .get("content").get(0).get("evaluationId").asLong();
        JsonNode draft = post(s.teacher(), "/api/v1/evaluations/" + evaluation + "/rubric/draft",
                Map.of("criteriaCount", 3), 200);
        assertThat(draft).hasSize(3);
        int total = 0;
        for (JsonNode c : draft) {
            total += c.get("weight").asInt();
        }
        assertThat(total).isEqualTo(100);
        // 50/30/30 → 45.45/27.27/27.27: el punto que falta va al mayor resto → 46/27/27
        assertThat(draft.get(0).get("weight").asInt()).isEqualTo(46);

        // la rúbrica propuesta se puede guardar tal cual
        List<Map<String, Object>> criteria = new ArrayList<>();
        draft.forEach(c -> criteria.add(Map.of("name", c.get("name").asText(), "weight", c.get("weight").asInt())));
        put(s.teacher(), "/api/v1/evaluations/" + evaluation + "/rubric", Map.of("criteria", criteria), 200);

        long session = post(s.teacher(), "/api/v1/attendance-sessions", Map.of("teachingPeriodId",
                s.context().teachingPeriodId(), "sessionDate", YEAR + "-02-03"), 201).get("evaluationId").asLong();
        assertError(post(s.teacher(), "/api/v1/evaluations/" + session + "/rubric/draft", Map.of(), 409), 409,
                "RUBRIC_NOT_SUPPORTED");
        assertError(post(newTeacher(), "/api/v1/evaluations/" + evaluation + "/rubric/draft", Map.of(), 404), 404,
                "RESOURCE_NOT_FOUND");
    }
}
