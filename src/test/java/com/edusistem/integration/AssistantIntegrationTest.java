package com.edusistem.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.edusistem.support.IntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Panel de pendientes y alertas tempranas. */
class AssistantIntegrationTest extends IntegrationTest {

    private static LocalDate today() {
        return LocalDate.now(ZoneId.of("America/Bogota"));
    }

    private JsonNode find(JsonNode list, String field, long value) {
        for (JsonNode n : list) {
            if (n.get(field).asLong() == value) {
                return n;
            }
        }
        return null;
    }

    private JsonNode classItem(JsonNode list, long teachingPeriodId) {
        for (JsonNode n : list) {
            if (n.get("classInfo").get("teachingPeriodId").asLong() == teachingPeriodId) {
                return n;
            }
        }
        return null;
    }

    @Test
    void pendingWorkListsAttendanceGradesReviewsAndClosingPeriods() {
        Teacher t = newTeacher();
        Context c = newContext(t);
        List<Student> students = importStudents(t, c, 2);
        LocalDate today = today();
        // clase activa hoy, sin configuración, cuyo periodo cierra en 5 días y con un bloque que ya empezó hoy
        long period = post(t, "/api/v1/academic-periods", Map.of("name", unique("Actual"),
                "startDate", today.minusDays(20).toString(), "endDate", today.plusDays(5).toString()), 201).get("id").asLong();
        long tp = post(t, "/api/v1/teaching-periods", Map.of("teachingAssignmentId", c.assignmentId(),
                "academicPeriodId", period), 201).get("id").asLong();
        post(t, "/api/v1/teaching-periods/" + tp + "/schedules", Map.of("dayOfWeek", today.getDayOfWeek().name(),
                "startTime", "00:00", "endTime", "00:30"), 201);
        long activity = post(t, "/api/v1/activities", Map.of("teachingPeriodId", tp, "name", "Taller vencido",
                "maximumScore", 5, "evaluationDate", today.minusDays(1) + "T08:00:00"), 201).get("id").asLong();
        post(t, "/api/v1/activities", Map.of("teachingPeriodId", tp, "name", "Taller futuro",
                "maximumScore", 5, "evaluationDate", today.plusDays(3) + "T08:00:00"), 201);
        put(t, "/api/v1/activities/" + activity + "/grades",
                Map.of("grades", List.of(Map.of("studentId", students.get(0).id(), "grade", 4))), 200);
        long exam = post(t, "/api/v1/exams", Map.of("teachingPeriodId", tp, "name", "Quiz", "numberOfQuestions", 2), 201)
                .get("id").asLong();
        jdbc.update("insert into exam_submissions (exam_id, student_id, student_code, status, created_at, updated_at)"
                + " values (?, ?, ?, 'REVIEW_REQUIRED', now(), now())", exam, students.get(0).id(), students.get(0).code());

        JsonNode pending = get(t, "/api/v1/assistant/pending", 200);
        JsonNode attendance = classItem(pending.get("missingAttendance"), tp);
        assertThat(attendance).isNotNull();
        assertThat(attendance.get("date").asText()).isEqualTo(today.toString());
        JsonNode ungraded = find(pending.get("ungradedEvaluations"), "activityId", activity);
        assertThat(ungraded.get("kind").asText()).isEqualTo("ACTIVITY");
        assertThat(ungraded.get("students").asInt()).isEqualTo(2);
        assertThat(ungraded.get("missing").asInt()).isEqualTo(1);
        assertThat(pending.get("ungradedEvaluations").findValuesAsText("name")).doesNotContain("Taller futuro");
        JsonNode review = find(pending.get("examsToReview"), "examId", exam);
        assertThat(review.get("reviewRequired").asInt()).isEqualTo(1);
        JsonNode closing = classItem(pending.get("closingPeriods"), tp);
        assertThat(closing.get("daysLeft").asLong()).isEqualTo(5);
        assertThat(closing.get("configurationComplete").asBoolean()).isFalse();
        assertThat(closing.get("studentsWithoutObservation").asInt()).isEqualTo(2);
        assertThat(closing.get("evaluationsWithMissingGrades").asInt()).isEqualTo(1);
        assertThat(pending.get("total").asInt()).isGreaterThanOrEqualTo(4);

        // tomar la asistencia y completar las notas quita los avisos
        post(t, "/api/v1/attendance-sessions/quick", Map.of("teachingPeriodId", tp, "sessionDate", today.toString()), 200);
        post(t, "/api/v1/activities/" + activity + "/grades/bulk", Map.of("mode", "FILL_MISSING", "grade", 0), 200);
        JsonNode after = get(t, "/api/v1/assistant/pending", 200);
        assertThat(classItem(after.get("missingAttendance"), tp)).isNull();
        assertThat(find(after.get("ungradedEvaluations"), "activityId", activity)).isNull();

        // los pendientes de un profesor no aparecen a otro
        JsonNode other = get(newTeacher(), "/api/v1/assistant/pending", 200);
        assertThat(other.get("total").asInt()).isZero();
        assertError(get(t, "/api/v1/assistant/pending?attendanceLookbackDays=99", 400), 400, "INVALID_PARAMETER");
    }

    @Test
    void atRiskFlagsLowGradesAbsencesMissingWorkAndDrops() {
        Teacher t = newTeacher();
        Context c = newContext(t);
        List<Student> students = importStudents(t, c, 3);
        Student low = students.get(0);
        Student fine = students.get(1);
        Student missing = students.get(2);
        long tp = c.teachingPeriodId();
        long taller = post(t, "/api/v1/activities", Map.of("teachingPeriodId", tp, "name", "Taller", "maximumScore", 5,
                "evaluationDate", YEAR + "-02-01T08:00:00"), 201).get("id").asLong();
        long proyecto = post(t, "/api/v1/activities", Map.of("teachingPeriodId", tp, "name", "Proyecto", "maximumScore", 5,
                "evaluationDate", YEAR + "-02-02T08:00:00"), 201).get("id").asLong();
        put(t, "/api/v1/activities/" + taller + "/grades", Map.of("grades", List.of(
                Map.of("studentId", low.id(), "grade", 1), Map.of("studentId", fine.id(), "grade", 5))), 200);
        put(t, "/api/v1/activities/" + proyecto + "/grades", Map.of("grades", List.of(
                Map.of("studentId", fine.id(), "grade", 5))), 200);
        for (int day = 3; day <= 5; day++) {
            post(t, "/api/v1/attendance-sessions/quick", Map.of("teachingPeriodId", tp, "sessionDate", YEAR + "-02-0" + day,
                    "exceptions", List.of(Map.of("studentId", low.id(), "status", "ABSENT"),
                            Map.of("studentId", missing.id(), "status", "EXCUSED"))), 200);
        }
        // periodo anterior de la misma clase: el estudiante "low" sacó 5/5 en todo
        long previousPeriod = post(t, "/api/v1/academic-periods", Map.of("name", unique("P0"),
                "startDate", YEAR + "-01-01", "endDate", YEAR + "-01-10"), 201).get("id").asLong();
        long previousTp = post(t, "/api/v1/teaching-periods", Map.of("teachingAssignmentId", c.assignmentId(),
                "academicPeriodId", previousPeriod), 201).get("id").asLong();
        put(t, "/api/v1/teaching-periods/" + previousTp + "/grading-configuration", Map.of("gradingScaleId",
                scaleId("Colombian 0-5"), "weights", List.of(Map.of("evaluationCategoryId", categoryId("ACTIVITIES"),
                        "weight", 100))), 200);
        long old = post(t, "/api/v1/activities", Map.of("teachingPeriodId", previousTp, "name", "Antiguo",
                "maximumScore", 5), 201).get("id").asLong();
        put(t, "/api/v1/activities/" + old + "/grades", Map.of("grades", List.of(Map.of("studentId", low.id(), "grade", 5))), 200);

        JsonNode report = get(t, "/api/v1/assistant/at-risk?teachingPeriodId=" + tp, 200);
        JsonNode lowRow = find(report.get("students"), "studentId", low.id());
        assertThat(lowRow.get("severity").asText()).isEqualTo("HIGH");
        // actividades 1/10 (peso 20) y asistencia 0/3 (peso 20); sin exámenes su peso no cuenta: 0.05 × 5 = 0.25
        assertThat(lowRow.get("projectedGrade").decimalValue()).isEqualByComparingTo("0.25");
        assertThat(lowRow.get("absences").asInt()).isEqualTo(3);
        assertThat(lowRow.get("previousGrade").decimalValue()).isEqualByComparingTo("5");
        List<String> codes = new ArrayList<>();
        lowRow.get("reasons").forEach(r -> codes.add(r.get("code").asText()));
        assertThat(codes).contains("LOW_PROJECTED_GRADE", "FREQUENT_ABSENCES", "GRADE_DROP").doesNotContain("MISSING_WORK");

        JsonNode missingRow = find(report.get("students"), "studentId", missing.id());
        assertThat(missingRow.get("missingEvaluations").size()).isEqualTo(2);
        assertThat(missingRow.get("absences").asInt()).isZero();
        assertThat(find(report.get("students"), "studentId", fine.id())).isNull();

        // umbrales configurables
        JsonNode strict = get(t, "/api/v1/assistant/at-risk?teachingPeriodId=" + tp + "&absences=4", 200);
        List<String> strictCodes = new ArrayList<>();
        find(strict.get("students"), "studentId", low.id()).get("reasons").forEach(r -> strictCodes.add(r.get("code").asText()));
        assertThat(strictCodes).doesNotContain("FREQUENT_ABSENCES");

        assertError(get(newTeacher(), "/api/v1/assistant/at-risk?teachingPeriodId=" + tp, 404), 404, "RESOURCE_NOT_FOUND");
        assertError(get(t, "/api/v1/assistant/at-risk?gradeDrop=2", 400), 400, "INVALID_THRESHOLDS");
    }
}
