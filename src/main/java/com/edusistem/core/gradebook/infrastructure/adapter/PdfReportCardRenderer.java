package com.edusistem.core.gradebook.infrastructure.adapter;

import com.edusistem.core.gradebook.domain.outputports.ReportCardRendererPort;
import com.edusistem.core.gradebook.domain.vo.ReportCardData;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.springframework.stereotype.Component;

/** Boletín en A4 con PDFBox: encabezado, nota del periodo, categorías, evaluaciones, asistencia y observación. */
@Component
public class PdfReportCardRenderer implements ReportCardRendererPort {

    private static final String REGULAR_FONT = "/org/apache/pdfbox/resources/ttf/LiberationSans-Regular.ttf";
    private static final float WIDTH = PDRectangle.A4.getWidth();
    private static final float HEIGHT = PDRectangle.A4.getHeight();
    private static final float MARGIN = 48;
    private static final float BOTTOM = 60;
    private static final float INK = 0.12f;
    private static final float MUTED = 0.45f;
    private static final float RULE = 0.82f;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    @Override
    public byte[] render(List<ReportCardData> cards) {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDFont regular = loadRegular(document);
            PDFont bold = regular instanceof PDType0Font ? loadBold(document) : new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            for (ReportCardData card : cards) {
                new CardWriter(document, regular, bold, card).write();
            }
            document.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not generate the report card PDF", e);
        }
    }

    private static PDFont loadRegular(PDDocument document) throws IOException {
        try (InputStream in = PdfReportCardRenderer.class.getResourceAsStream(REGULAR_FONT)) {
            return in == null ? new PDType1Font(Standard14Fonts.FontName.HELVETICA) : PDType0Font.load(document, in, true);
        }
    }

    private static PDFont loadBold(PDDocument document) throws IOException {
        try (InputStream in = PdfReportCardRenderer.class.getResourceAsStream(REGULAR_FONT.replace("Regular", "Bold"))) {
            return in == null ? new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD) : PDType0Font.load(document, in, true);
        }
    }

    /** Escribe un boletín de arriba hacia abajo y abre página nueva cuando no cabe. */
    private static final class CardWriter {

        private final PDDocument document;
        private final PDFont regular;
        private final PDFont bold;
        private final ReportCardData card;
        private PDPageContentStream cs;
        private float y;
        private int pageNumber;

        CardWriter(PDDocument document, PDFont regular, PDFont bold, ReportCardData card) {
            this.document = document;
            this.regular = regular;
            this.bold = bold;
            this.card = card;
        }

        void write() throws IOException {
            newPage();
            header();
            summary();
            categories();
            evaluations();
            attendance();
            observation();
            cs.close();
        }

        private void newPage() throws IOException {
            if (cs != null) {
                cs.close();
            }
            PDPage page = new PDPage(PDRectangle.A4);
            document.addPage(page);
            cs = new PDPageContentStream(document, page);
            pageNumber++;
            y = MARGIN;
            String footer = "Generado el " + card.generatedAt().format(DATE_TIME) + "  ·  " + card.studentName()
                    + "  ·  Página " + pageNumber;
            text(regular, 7.5f, MUTED, MARGIN, HEIGHT - 30, footer);
            if (pageNumber > 1) {
                text(bold, 10, INK, MARGIN, y, card.studentName() + " — " + card.subjectName() + " (continuación)");
                y += 22;
            }
        }

        private void ensure(float space) throws IOException {
            if (y + space > HEIGHT - BOTTOM) {
                newPage();
            }
        }

        private void header() throws IOException {
            text(bold, 8, MUTED, MARGIN, y, "INFORME DE PERIODO");
            y += 20;
            text(bold, 18, INK, MARGIN, y, card.studentName());
            y += 16;
            String period = card.academicPeriodName() + " (" + card.periodStart().format(DATE) + " – "
                    + card.periodEnd().format(DATE) + ")";
            text(regular, 10, MUTED, MARGIN, y, "Código " + card.studentCode() + "  ·  " + card.subjectName() + "  ·  "
                    + card.groupName() + "  ·  " + period);
            y += 14;
            rule();
            y += 14;
        }

        private void summary() throws IOException {
            if (card.periodGrade() == null) {
                text(regular, 10, MUTED, MARGIN, y + 10,
                        "La nota del periodo aparecerá cuando la clase tenga la escala y los pesos completos.");
                y += 30;
                return;
            }
            text(bold, 8, MUTED, MARGIN, y, "NOTA DEL PERIODO");
            text(bold, 30, INK, MARGIN, y + 34, plain(card.periodGrade()));
            float x = MARGIN + 110;
            text(regular, 10, MUTED, x, y + 16, "Escala " + card.scaleLabel()
                    + (card.passingGrade() == null ? "" : "  ·  Mínima para aprobar " + plain(card.passingGrade())));
            if (card.passing() != null) {
                text(bold, 12, INK, x, y + 34, card.passing() ? "Aprobado" : "No aprobado");
            }
            y += 52;
        }

        private void categories() throws IOException {
            if (card.categories().isEmpty()) {
                return;
            }
            section("CATEGORÍAS");
            float[] cols = {MARGIN, MARGIN + 300, MARGIN + 400};
            row(bold, 8.5f, MUTED, cols, "Categoría", "Peso", "Nota");
            for (ReportCardData.Category c : card.categories()) {
                ensure(16);
                row(regular, 10, INK, cols, c.name(), plain(c.weight()) + " %", plain(c.grade()));
            }
            y += 8;
        }

        private void evaluations() throws IOException {
            section("EVALUACIONES");
            if (card.evaluations().isEmpty()) {
                text(regular, 10, MUTED, MARGIN, y, "Aún no hay evaluaciones en esta clase.");
                y += 18;
                return;
            }
            float[] cols = {MARGIN, MARGIN + 62, MARGIN + 290, MARGIN + 390};
            row(bold, 8.5f, MUTED, cols, "Fecha", "Evaluación", "Categoría", "Resultado");
            for (ReportCardData.Evaluation e : card.evaluations()) {
                ensure(30);
                String result = e.earned() == null ? "Sin nota"
                        : plain(e.earned()) + " / " + plain(e.maximumScore()) + (e.pending() ? " (provisional)" : "");
                row(regular, 10, INK, cols, e.date() == null ? "—" : e.date().format(DATE),
                        fit(regular, 10, e.name(), cols[2] - cols[1] - 8), fit(regular, 10, e.categoryName(),
                                cols[3] - cols[2] - 8), result);
                if (e.comment() != null && !e.comment().isBlank()) {
                    for (String line : wrap(regular, 8.5f, "“" + e.comment() + "”", WIDTH - MARGIN - cols[1])) {
                        ensure(12);
                        text(regular, 8.5f, MUTED, cols[1], y, line);
                        y += 11;
                    }
                    y += 3;
                }
            }
            y += 8;
        }

        private void attendance() throws IOException {
            ReportCardData.Attendance a = card.attendance();
            if (a.sessions() == 0) {
                return;
            }
            section("ASISTENCIA");
            ensure(18);
            text(regular, 10, INK, MARGIN, y, a.present() + " asistencias y " + a.absent() + " inasistencias de "
                    + a.sessions() + " clases" + (a.notCounted() == 0 ? "" : " (" + a.notCounted()
                    + " con excusa o sin registro)"));
            y += 20;
        }

        private void observation() throws IOException {
            if (card.observation() == null || card.observation().isBlank()) {
                return;
            }
            section("OBSERVACIONES DEL DOCENTE");
            for (String line : wrap(regular, 10.5f, card.observation(), WIDTH - 2 * MARGIN)) {
                ensure(15);
                text(regular, 10.5f, INK, MARGIN, y, line);
                y += 14;
            }
        }

        private void section(String title) throws IOException {
            ensure(40);
            y += 6;
            text(bold, 8.5f, MUTED, MARGIN, y, title);
            y += 6;
            rule();
            y += 14;
        }

        private void row(PDFont font, float size, float gray, float[] cols, String... values) throws IOException {
            for (int i = 0; i < values.length; i++) {
                text(font, size, gray, cols[i], y, values[i]);
            }
            y += size + 6;
        }

        private void rule() throws IOException {
            cs.setStrokingColor(RULE);
            cs.setLineWidth(0.6f);
            cs.moveTo(MARGIN, HEIGHT - y);
            cs.lineTo(WIDTH - MARGIN, HEIGHT - y);
            cs.stroke();
        }

        /** {@code yTop} medido desde el borde superior (línea base del texto). */
        private void text(PDFont font, float size, float gray, float x, float yTop, String value) throws IOException {
            cs.beginText();
            cs.setFont(font, size);
            cs.setNonStrokingColor(gray);
            cs.newLineAtOffset(x, HEIGHT - yTop);
            cs.showText(sanitize(font, value));
            cs.endText();
        }
    }

    static String plain(BigDecimal value) {
        return value == null ? "—" : value.stripTrailingZeros().toPlainString();
    }

    static String sanitize(PDFont font, String value) {
        StringBuilder sb = new StringBuilder();
        (value == null ? "" : value).replace('\n', ' ').replace('\r', ' ').replace('\t', ' ').codePoints().forEach(cp -> {
            String c = Character.toString(cp);
            try {
                font.encode(c);
                sb.append(c);
            } catch (IllegalArgumentException | IOException e) {
                sb.append('?');
            }
        });
        return sb.toString();
    }

    static float width(PDFont font, float size, String value) throws IOException {
        return font.getStringWidth(sanitize(font, value)) / 1000 * size;
    }

    static String fit(PDFont font, float size, String value, float maxWidth) throws IOException {
        if (value == null || width(font, size, value) <= maxWidth) {
            return value == null ? "" : value;
        }
        String clean = value;
        while (!clean.isEmpty() && width(font, size, clean + "…") > maxWidth) {
            clean = clean.substring(0, clean.length() - 1);
        }
        return clean.strip() + "…";
    }

    /** Parte el texto en líneas que caben en {@code maxWidth}; respeta los saltos de párrafo. */
    static List<String> wrap(PDFont font, float size, String value, float maxWidth) throws IOException {
        List<String> lines = new ArrayList<>();
        for (String paragraph : value.split("\\R")) {
            StringBuilder line = new StringBuilder();
            for (String word : paragraph.split(" ")) {
                String candidate = line.isEmpty() ? word : line + " " + word;
                if (width(font, size, candidate) <= maxWidth) {
                    line = new StringBuilder(candidate);
                } else {
                    if (!line.isEmpty()) {
                        lines.add(line.toString());
                    }
                    line = new StringBuilder(fit(font, size, word, maxWidth));
                }
            }
            lines.add(line.toString());
        }
        return lines;
    }
}
