package com.edusistem.core.assistant.domain.outputports;

import com.edusistem.core.assistant.domain.vo.PendingWork;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

/** Lecturas que cruzan módulos para armar los pendientes del profesor; todas filtran por su teacher_id. */
public interface PendingWorkQueryPort {

    /**
     * Actividades y exámenes con fecha anterior o igual a {@code dueBy}, en clases activas cuyo periodo académico
     * termina en o después de {@code periodEndsOnOrAfter}, a los que les falta la nota de algún estudiante activo.
     */
    List<PendingWork.UngradedEvaluation> findUngraded(Long teacherId, LocalDateTime dueBy, LocalDate periodEndsOnOrAfter);

    /** Clases y fechas entre {@code from} y {@code to} que ya tienen asistencia registrada (al menos un registro). */
    Set<AttendanceTaken> findAttendanceTaken(Long teacherId, LocalDate from, LocalDate to);

    /** Exámenes con hojas en REVIEW_REQUIRED o FAILED de estudiantes activos. */
    List<PendingWork.ExamReview> findExamsToReview(Long teacherId);

    /** Clases activas cuyo periodo académico termina entre {@code from} y {@code to} (evaluationsWithMissingGrades = 0). */
    List<PendingWork.ClosingPeriod> findClosingPeriods(Long teacherId, LocalDate from, LocalDate to);

    record AttendanceTaken(Long teachingPeriodId, LocalDate date) {
    }
}
