package com.edusistem.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edusistem.core.exam.domain.enums.AnswerDetectionStatus;
import com.edusistem.core.exam.domain.exceptions.AnswerSheetProcessingException;
import com.edusistem.core.exam.domain.service.BubbleClassifier;
import com.edusistem.core.exam.domain.vo.AnswerSheetData;
import com.edusistem.core.exam.domain.vo.AnswerSheetLayout;
import com.edusistem.core.exam.domain.vo.BubbleReading;
import com.edusistem.core.exam.domain.vo.DetectedAnswer;
import com.edusistem.core.exam.domain.vo.OmrThresholds;
import com.edusistem.core.exam.domain.vo.QrPayload;
import com.edusistem.core.exam.domain.vo.SheetScan;
import com.edusistem.core.exam.infrastructure.adapter.omr.AnswerSheetProcessorAdapter;
import com.edusistem.core.exam.infrastructure.adapter.pdf.PdfAnswerSheetRenderer;
import com.edusistem.support.SheetImages;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Recorre el pipeline real: PDF generado → "foto" con marcas → QR + hoja + burbujas → clasificación. */
class AnswerSheetProcessingTest {

    private static final float DPI = 200;
    private static final AnswerSheetLayout LAYOUT = new AnswerSheetLayout(30, 4);
    private static final String QR = QrPayload.encode(7, "EST-000123");

    private static final AnswerSheetProcessorAdapter PROCESSOR = new AnswerSheetProcessorAdapter();
    private static final BubbleClassifier CLASSIFIER = new BubbleClassifier(OmrThresholds.defaults());
    private static byte[] pdf;

    @BeforeAll
    static void generateSheet() {
        pdf = new PdfAnswerSheetRenderer().render(List.of(new AnswerSheetData("Parcial 1 - Álgebra", "Matemáticas",
                "10° A", "Pérez Ana", "EST-000123", QR, LAYOUT)));
    }

    private static BufferedImage blankSheet() {
        return SheetImages.render(pdf, 0, DPI);
    }

    /** Respuestas conocidas: 1→A 2→B 3→C 4→D 5→(vacía) 6→A+C (múltiple) 7→B con marca débil; resto→A. */
    private static BufferedImage answeredSheet() {
        BufferedImage img = blankSheet();
        SheetImages.mark(img, LAYOUT, DPI, 1, 0);
        SheetImages.mark(img, LAYOUT, DPI, 2, 1);
        SheetImages.mark(img, LAYOUT, DPI, 3, 2);
        SheetImages.mark(img, LAYOUT, DPI, 4, 3);
        SheetImages.mark(img, LAYOUT, DPI, 6, 0);
        SheetImages.mark(img, LAYOUT, DPI, 6, 2);
        SheetImages.fill(img, LAYOUT, DPI, 7, 1, 2.6, 60); // marca pequeña/débil
        for (int q = 8; q <= 30; q++) {
            SheetImages.mark(img, LAYOUT, DPI, q, 0);
        }
        return img;
    }

    private static void assertReadsExpectedAnswers(byte[] image) {
        assertThat(PROCESSOR.readQrCode(image)).contains(QR);
        BubbleReading reading = PROCESSOR.readBubbles(image, LAYOUT);
        List<DetectedAnswer> answers = CLASSIFIER.classify(reading);
        assertThat(answers).hasSize(30);
        assertThat(answers.get(0)).matches(a -> a.status() == AnswerDetectionStatus.MARKED && "A".equals(a.selectedOption()));
        assertThat(answers.get(1)).matches(a -> a.status() == AnswerDetectionStatus.MARKED && "B".equals(a.selectedOption()));
        assertThat(answers.get(2)).matches(a -> a.status() == AnswerDetectionStatus.MARKED && "C".equals(a.selectedOption()));
        assertThat(answers.get(3)).matches(a -> a.status() == AnswerDetectionStatus.MARKED && "D".equals(a.selectedOption()));
        assertThat(answers.get(4).status()).isEqualTo(AnswerDetectionStatus.EMPTY);
        assertThat(answers.get(4).selectedOption()).isNull();
        assertThat(answers.get(5).status()).isEqualTo(AnswerDetectionStatus.MULTIPLE_MARK);
        assertThat(answers.get(5).selectedOption()).isNull();
        assertThat(answers.get(6).status()).isEqualTo(AnswerDetectionStatus.REVIEW_REQUIRED);
        for (int q = 8; q <= 30; q++) {
            assertThat(answers.get(q - 1).selectedOption()).as("question %d", q).isEqualTo("A");
            assertThat(answers.get(q - 1).status()).as("question %d", q).isEqualTo(AnswerDetectionStatus.MARKED);
        }
    }

    @Test
    void generatedPdfHasOnePagePerSheet() {
        assertThat(SheetImages.pageCount(pdf)).isEqualTo(1);
        assertThat(new String(pdf, 0, 4)).isEqualTo("%PDF");
    }

    @Test
    void readsQrAndAnswersFromACleanScan() {
        assertReadsExpectedAnswers(SheetImages.png(answeredSheet()));
    }

    @Test
    void readsACompleteGrayPencilMark() {
        BufferedImage image = blankSheet();
        SheetImages.fill(image, LAYOUT, DPI, 1, 1, 5.0, 150);

        List<DetectedAnswer> answers = CLASSIFIER.classify(PROCESSOR.readBubbles(SheetImages.png(image), LAYOUT));

        assertThat(answers.get(0).status()).isEqualTo(AnswerDetectionStatus.MARKED);
        assertThat(answers.get(0).selectedOption()).isEqualTo("B");
        assertThat(answers.subList(1, answers.size()))
                .allMatch(a -> a.status() == AnswerDetectionStatus.EMPTY && a.selectedOption() == null);
    }

    @Test
    void aRowWithEveryOptionFilledIsAMultipleMarkNotAnEmptyAnswer() {
        BufferedImage image = blankSheet();
        for (int o = 0; o < 4; o++) {
            SheetImages.mark(image, LAYOUT, DPI, 2, o);
        }

        List<DetectedAnswer> answers = CLASSIFIER.classify(PROCESSOR.readBubbles(SheetImages.png(image), LAYOUT));

        assertThat(answers.get(1).status()).isEqualTo(AnswerDetectionStatus.MULTIPLE_MARK);
        assertThat(answers.get(1).selectedOption()).isNull();
    }

    @Test
    void bothOptionsOfATwoOptionQuestionAreAMultipleMark() {
        AnswerSheetLayout trueFalse = new AnswerSheetLayout(10, 2);
        byte[] sheet = new PdfAnswerSheetRenderer().render(List.of(new AnswerSheetData("V/F", "Ciencias", "10° A",
                "Pérez Ana", "EST-000123", QR, trueFalse)));
        BufferedImage image = SheetImages.render(sheet, 0, DPI);
        SheetImages.mark(image, trueFalse, DPI, 1, 0);
        SheetImages.mark(image, trueFalse, DPI, 1, 1);
        SheetImages.mark(image, trueFalse, DPI, 2, 1);

        List<DetectedAnswer> answers = CLASSIFIER.classify(PROCESSOR.readBubbles(SheetImages.png(image), trueFalse));

        assertThat(answers.get(0).status()).isEqualTo(AnswerDetectionStatus.MULTIPLE_MARK);
        assertThat(answers.get(1)).matches(a -> a.status() == AnswerDetectionStatus.MARKED && "B".equals(a.selectedOption()));
    }

    @Test
    void scanDecodesOnceAndReturnsTheQrAndTheReading() {
        SheetScan scan = PROCESSOR.scan(SheetImages.png(answeredSheet()), LAYOUT);
        assertThat(scan.qrText()).isEqualTo(QR);
        assertThat(scan.isReadable()).isTrue();
        assertThat(CLASSIFIER.classify(scan.requireReading()).get(0).selectedOption()).isEqualTo("A");
    }

    @Test
    void scanOfAPageWithoutMarkersKeepsTheReasonInsteadOfThrowing() {
        BufferedImage blank = new BufferedImage(800, 1100, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = blank.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 800, 1100);
        g.dispose();

        SheetScan scan = PROCESSOR.scan(SheetImages.png(blank), LAYOUT);

        assertThat(scan.qrText()).isNull();
        assertThat(scan.isReadable()).isFalse();
        assertThat(scan.readErrorCode()).isEqualTo("SHEET_NOT_DETECTED");
        assertThatThrownBy(scan::requireReading).isInstanceOf(AnswerSheetProcessingException.class);
    }

    @Test
    void readsAnswersFromAnUpsideDownPhotoWithShadowNoiseAndBlur() {
        BufferedImage photo = SheetImages.photo(SheetImages.rotate180(answeredSheet()), 0, 0.8);
        assertReadsExpectedAnswers(SheetImages.jpeg(photo));
    }

    @Test
    void readsAnswersFromASlightlyRotatedPhoto() {
        BufferedImage photo = SheetImages.photo(answeredSheet(), 7, 0.75);
        assertReadsExpectedAnswers(SheetImages.jpeg(photo));
    }

    @Test
    void blankSheetIsReadAsAllEmpty() {
        byte[] image = SheetImages.png(blankSheet());
        List<DetectedAnswer> answers = CLASSIFIER.classify(PROCESSOR.readBubbles(image, LAYOUT));
        assertThat(answers).allMatch(a -> a.status() == AnswerDetectionStatus.EMPTY && a.selectedOption() == null);
    }

    @Test
    void imageWithoutQrYieldsEmptyOptional() {
        BufferedImage img = new BufferedImage(600, 800, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 600, 800);
        g.dispose();
        Optional<String> qr = PROCESSOR.readQrCode(SheetImages.png(img));
        assertThat(qr).isEmpty();
    }

    @Test
    void imageThatIsNotASheetFailsWithSheetNotDetected() {
        BufferedImage img = new BufferedImage(800, 1100, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 800, 1100);
        g.dispose();
        assertThatThrownBy(() -> PROCESSOR.readBubbles(SheetImages.png(img), LAYOUT))
                .isInstanceOf(AnswerSheetProcessingException.class)
                .extracting("code").isEqualTo("SHEET_NOT_DETECTED");
    }

    @Test
    void supportsSheetsWithSeveralColumnsAndMoreOptions() {
        AnswerSheetLayout big = new AnswerSheetLayout(60, 5);
        byte[] bigPdf = new PdfAnswerSheetRenderer().render(List.of(new AnswerSheetData("Examen largo", "Física", "11° B",
                "Gómez Luis", "EST-000999", QrPayload.encode(9, "EST-000999"), big)));
        BufferedImage img = SheetImages.render(bigPdf, 0, DPI);
        SheetImages.mark(img, big, DPI, 1, 4);   // columna 1, opción E
        SheetImages.mark(img, big, DPI, 30, 2);  // columna 2
        SheetImages.mark(img, big, DPI, 60, 1);  // última pregunta, columna 3
        List<DetectedAnswer> answers = CLASSIFIER.classify(PROCESSOR.readBubbles(SheetImages.png(img), big));
        assertThat(answers.get(0).selectedOption()).isEqualTo("E");
        assertThat(answers.get(29).selectedOption()).isEqualTo("C");
        assertThat(answers.get(59).selectedOption()).isEqualTo("B");
        assertThat(answers.get(1).status()).isEqualTo(AnswerDetectionStatus.EMPTY);
    }

    @Test
    void readsAFullSheetOfOneHundredQuestionsWithSixOptionsFromAPhoto() {
        AnswerSheetLayout full = new AnswerSheetLayout(100, 6);
        byte[] fullPdf = new PdfAnswerSheetRenderer().render(List.of(new AnswerSheetData("Simulacro final", "Química",
                "11° A", "Ruiz Eva", "EST-000555", QrPayload.encode(11, "EST-000555"), full)));
        BufferedImage img = SheetImages.render(fullPdf, 0, DPI);
        // F junto a los números de la columna siguiente y A junto al número propio, en todas las columnas.
        int[][] marks = {{1, 5}, {25, 5}, {26, 0}, {50, 5}, {51, 0}, {75, 5}, {76, 0}, {100, 5}, {13, 2}, {88, 3}};
        for (int[] m : marks) {
            SheetImages.mark(img, full, DPI, m[0], m[1]);
        }
        BufferedImage photo = SheetImages.photo(img, -5, 0.8);
        List<DetectedAnswer> answers = CLASSIFIER.classify(PROCESSOR.readBubbles(SheetImages.jpeg(photo), full));
        for (int[] m : marks) {
            DetectedAnswer a = answers.get(m[0] - 1);
            assertThat(a.status()).as("question %d", m[0]).isEqualTo(AnswerDetectionStatus.MARKED);
            assertThat(a.selectedOption()).as("question %d", m[0])
                    .isEqualTo(String.valueOf(AnswerSheetLayout.optionLetter(m[1])));
        }
        assertThat(answers.stream().filter(a -> a.status() == AnswerDetectionStatus.EMPTY)).hasSize(100 - marks.length);
    }
}
