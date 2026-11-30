package com.edusistem.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.edusistem.support.IntegrationTest;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/** Boletín del periodo en PDF, individual y de todo el grupo. */
class ReportCardIntegrationTest extends IntegrationTest {

    private record Pdf(int pages, String text) {
    }

    private Pdf pdf(MvcResult result) throws IOException {
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        assertThat(result.getResponse().getContentType()).isEqualTo("application/pdf");
        try (PDDocument doc = Loader.loadPDF(result.getResponse().getContentAsByteArray())) {
            return new Pdf(doc.getNumberOfPages(), new PDFTextStripper().getText(doc));
        }
    }

    @Test
    void reportCardShowsGradesAttendanceAndObservation() throws IOException {
        Teacher t = newTeacher();
        Context c = newContext(t);
        List<Student> students = importStudents(t, c, 2);
        Student s = students.get(0);
        long taller = post(t, "/api/v1/activities", Map.of("teachingPeriodId", c.teachingPeriodId(),
                "name", "Taller de comprensión", "maximumScore", 5, "evaluationDate", YEAR + "-02-01T08:00:00"), 201)
                .get("id").asLong();
        put(t, "/api/v1/activities/" + taller + "/grades", Map.of("grades", List.of(
                Map.of("studentId", s.id(), "grade", 4.5, "comment", "Muy buen análisis del texto"))), 200);
        // muchas actividades para forzar más de una página
        for (int i = 1; i <= 40; i++) {
            post(t, "/api/v1/activities", Map.of("teachingPeriodId", c.teachingPeriodId(), "name", "Tarea " + i,
                    "maximumScore", 5), 201);
        }
        post(t, "/api/v1/attendance-sessions/quick", Map.of("teachingPeriodId", c.teachingPeriodId(),
                "sessionDate", YEAR + "-02-03", "exceptions", List.of(Map.of("studentId", s.id(), "status", "ABSENT"))), 200);
        post(t, "/api/v1/attendance-sessions/quick", Map.of("teachingPeriodId", c.teachingPeriodId(),
                "sessionDate", YEAR + "-02-04"), 200);
        put(t, "/api/v1/teaching-periods/" + c.teachingPeriodId() + "/students/" + s.id() + "/observation",
                Map.of("text", "Ñandú participó con entusiasmo y mejoró su comprensión lectora."), 200);

        Pdf single = pdf(download(t, "/api/v1/teaching-periods/" + c.teachingPeriodId() + "/students/" + s.id()
                + "/report-card"));
        assertThat(single.pages()).isGreaterThanOrEqualTo(2);
        assertThat(single.text()).contains("Apellido1 Nombre1", "Taller de comprensión", "4.5 / 5",
                "Muy buen análisis del texto", "1 asistencias y 1 inasistencias de 2 clases",
                "Ñandú participó con entusiasmo", "NOTA DEL PERIODO", "Sin nota");

        Pdf group = pdf(download(t, "/api/v1/teaching-periods/" + c.teachingPeriodId() + "/report-cards"));
        assertThat(group.text()).contains("Apellido1 Nombre1", "Apellido2 Nombre2");
        assertThat(group.pages()).isGreaterThan(single.pages());

        assertError(parse(download(newTeacher(), "/api/v1/teaching-periods/" + c.teachingPeriodId()
                + "/report-cards"), 404), 404, "RESOURCE_NOT_FOUND");
    }
}
