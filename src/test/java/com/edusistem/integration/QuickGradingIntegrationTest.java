package com.edusistem.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.edusistem.support.IntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Asistencia en un toque y calificación en lote. */
class QuickGradingIntegrationTest extends IntegrationTest {

    private Map<Long, String> statuses(JsonNode details) {
        Map<Long, String> result = new HashMap<>();
        details.get("students").forEach(s -> result.put(s.get("studentId").asLong(),
                s.get("status").isNull() ? null : s.get("status").asText()));
        return result;
    }

    @Test
    void quickAttendanceMarksEveryoneAndKeepsWhatWasAlreadyTaken() {
        Teacher t = newTeacher();
        Context c = newContext(t);
        List<Student> students = importStudents(t, c, 3);
        long a = students.get(0).id();
        long b = students.get(1).id();
        long d = students.get(2).id();

        JsonNode first = post(t, "/api/v1/attendance-sessions/quick", Map.of("teachingPeriodId", c.teachingPeriodId(),
                "sessionDate", YEAR + "-02-03", "exceptions", List.of(Map.of("studentId", b, "status", "ABSENT"))), 200);
        assertThat(statuses(first)).containsEntry(a, "PRESENT").containsEntry(b, "ABSENT").containsEntry(d, "PRESENT");
        long sessionId = first.get("session").get("id").asLong();

        // repetir el mismo día reutiliza la sesión y no pisa lo ya tomado (b sigue ausente)
        JsonNode again = post(t, "/api/v1/attendance-sessions/quick", Map.of("teachingPeriodId", c.teachingPeriodId(),
                "sessionDate", YEAR + "-02-03", "exceptions", List.of(Map.of("studentId", d, "status", "EXCUSED"))), 200);
        assertThat(again.get("session").get("id").asLong()).isEqualTo(sessionId);
        assertThat(statuses(again)).containsEntry(b, "ABSENT").containsEntry(d, "EXCUSED");

        // copiar la clase anterior
        JsonNode copied = post(t, "/api/v1/attendance-sessions/quick", Map.of("teachingPeriodId", c.teachingPeriodId(),
                "sessionDate", YEAR + "-02-04", "copyFromPrevious", true), 200);
        assertThat(statuses(copied)).containsEntry(a, "PRESENT").containsEntry(b, "ABSENT").containsEntry(d, "EXCUSED");

        JsonNode error = post(t, "/api/v1/attendance-sessions/quick", Map.of("teachingPeriodId", c.teachingPeriodId(),
                "sessionDate", YEAR + "-02-05", "exceptions", List.of(Map.of("studentId", 999999999L, "status", "ABSENT"))), 400);
        assertError(error, 400, "STUDENT_NOT_IN_GROUP");
        assertError(post(newTeacher(), "/api/v1/attendance-sessions/quick", Map.of("teachingPeriodId",
                c.teachingPeriodId(), "sessionDate", YEAR + "-02-05"), 404), 404, "RESOURCE_NOT_FOUND");
    }

    private static BigDecimal dec(String value) {
        return new BigDecimal(value).stripTrailingZeros();
    }

    private Map<Long, BigDecimal> grades(JsonNode list) {
        Map<Long, BigDecimal> result = new HashMap<>();
        list.forEach(g -> result.put(g.get("studentId").asLong(), g.get("grade").isNull() ? null : g.get("grade").decimalValue().stripTrailingZeros()));
        return result;
    }

    @Test
    void bulkGradingFillsAppliesAndPastes() {
        Teacher t = newTeacher();
        Context c = newContext(t);
        List<Student> students = importStudents(t, c, 3);
        long activity = post(t, "/api/v1/activities", Map.of("teachingPeriodId", c.teachingPeriodId(), "name", "Taller",
                "maximumScore", 5), 201).get("id").asLong();
        String bulk = "/api/v1/activities/" + activity + "/grades/bulk";
        put(t, "/api/v1/activities/" + activity + "/grades/" + students.get(0).id(),
                Map.of("grade", 4.5, "comment", "Excelente"), 200);

        JsonNode filled = post(t, bulk, Map.of("mode", "FILL_MISSING", "grade", 0, "comment", "No entregó"), 200);
        assertThat(grades(filled)).containsEntry(students.get(0).id(), dec("4.50"))
                .containsEntry(students.get(1).id(), dec("0.00"))
                .containsEntry(students.get(2).id(), dec("0.00"));

        JsonNode applied = post(t, bulk, Map.of("mode", "APPLY_TO_SELECTED", "grade", 3,
                "studentIds", List.of(students.get(1).id(), students.get(2).id())), 200);
        assertThat(grades(applied)).containsEntry(students.get(1).id(), dec("3.00"));
        // sin comentario nuevo se conserva el anterior
        applied.forEach(g -> {
            if (g.get("studentId").asLong() == students.get(1).id()) {
                assertThat(g.get("comment").asText()).isEqualTo("No entregó");
            }
        });

        // columna en el orden de la lista: la línea vacía deja igual al segundo
        JsonNode list = get(t, "/api/v1/activities/" + activity + "/grades", 200);
        long firstInList = list.get(0).get("studentId").asLong();
        long secondInList = list.get(1).get("studentId").asLong();
        long thirdInList = list.get(2).get("studentId").asLong();
        BigDecimal secondBefore = grades(list).get(secondInList);
        JsonNode pasted = post(t, bulk, Map.of("mode", "PASTE", "pasted", "4,8\n\n2.5\n"), 200);
        assertThat(grades(pasted)).containsEntry(firstInList, dec("4.80"))
                .containsEntry(secondInList, secondBefore).containsEntry(thirdInList, dec("2.50"));

        // dos columnas por código, con encabezado
        JsonNode byCode = post(t, bulk, Map.of("mode", "PASTE",
                "pasted", "Código\tNota\n" + students.get(2).code() + "\t1,5"), 200);
        assertThat(grades(byCode)).containsEntry(students.get(2).id(), dec("1.50"));

        assertError(post(t, bulk, Map.of("mode", "PASTE", "pasted", "4\n3"), 400), 400, "PASTE_COUNT_MISMATCH");
        assertError(post(t, bulk, Map.of("mode", "PASTE", "pasted", "X1\t4"), 400), 400, "PASTE_UNKNOWN_STUDENT");
        assertError(post(t, bulk, Map.of("mode", "PASTE", "pasted", "4\nseis\n3"), 400), 400, "PASTE_INVALID_GRADE");
        // todo o nada: una nota fuera de rango no guarda las demás
        assertError(post(t, bulk, Map.of("mode", "PASTE", "pasted", "1\n1\n9"), 400), 400, "GRADE_OUT_OF_RANGE");
        assertThat(grades(get(t, "/api/v1/activities/" + activity + "/grades", 200)).get(firstInList))
                .isEqualByComparingTo("4.80");
    }
}
