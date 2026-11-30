package com.edusistem.core.exam.application.use_case.dtos;

import com.edusistem.core.exam.domain.vo.SheetScan;
import java.math.BigDecimal;

public final class SubmissionCommands {

    private SubmissionCommands() {
    }

    /**
     * {@code studentId} solo se usa cuando el QR no es legible (asignación manual) o para verificar coherencia.
     * {@code scan}: análisis ya hecho de {@code image} (lo aporta el lote para no decodificarla otra vez); nulo = analizarla.
     * {@code versionCode}: versión del examen cuando el QR no es legible y el examen tiene versiones.
     */
    public record Submit(Long teacherId, Long examId, byte[] image, String fileName, Long studentId, boolean replace,
                         SheetScan scan, String versionCode) {

        public Submit(Long teacherId, Long examId, byte[] image, String fileName, Long studentId, boolean replace) {
            this(teacherId, examId, image, fileName, studentId, replace, null, null);
        }

        public Submit(Long teacherId, Long examId, byte[] image, String fileName, Long studentId, boolean replace,
                      SheetScan scan) {
            this(teacherId, examId, image, fileName, studentId, replace, scan, null);
        }
    }

    /** PDF con varias hojas escaneadas; cada estudiante se identifica solo por el QR de su hoja. */
    public record SubmitBatch(Long teacherId, Long examId, byte[] pdf, String fileName, boolean replace) {
    }

    public record UpdateAnswer(Long teacherId, Long examId, Long submissionId, int questionNumber,
                               String selectedOption, String reason) {
    }

    public record UpdateFinalGrade(Long teacherId, Long examId, Long submissionId, BigDecimal finalGrade, String reason) {
    }
}
