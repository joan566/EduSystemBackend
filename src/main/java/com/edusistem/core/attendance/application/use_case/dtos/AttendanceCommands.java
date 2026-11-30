package com.edusistem.core.attendance.application.use_case.dtos;

import com.edusistem.core.attendance.domain.enums.AttendanceStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class AttendanceCommands {

    private AttendanceCommands() {
    }

    /** {@code name} y {@code maximumScore} son opcionales (por defecto "Asistencia <fecha>" y 1). */
    public record CreateSession(Long teacherId, Long teachingPeriodId, LocalDate sessionDate, String name,
                                BigDecimal maximumScore) {
    }

    public record RecordInput(Long studentId, AttendanceStatus status, String observation) {
    }

    public record RecordAttendance(Long teacherId, Long sessionId, List<RecordInput> records) {
    }

    /**
     * Toma la asistencia del día en un solo paso: usa (o crea) la sesión de {@code sessionDate} y registra a todo el
     * grupo. Los estudiantes de {@code exceptions} reciben su estado; los demás que aún no tengan registro reciben el
     * de la sesión anterior (si {@code copyFromPrevious}) o {@code defaultStatus} (PRESENT si es nulo). Los registros
     * que ya existían en la sesión del día se conservan salvo que vengan en {@code exceptions}.
     */
    public record QuickRecord(Long teacherId, Long teachingPeriodId, LocalDate sessionDate,
                              AttendanceStatus defaultStatus, boolean copyFromPrevious, List<RecordInput> exceptions) {
    }
}
