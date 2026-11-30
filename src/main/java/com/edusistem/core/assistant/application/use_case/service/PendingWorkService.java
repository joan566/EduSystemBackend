package com.edusistem.core.assistant.application.use_case.service;

import com.edusistem.core.academic.domain.inputports.QueryTeacherScheduleUseCase;
import com.edusistem.core.academic.domain.vo.ScheduleCalendar;
import com.edusistem.core.academic.domain.vo.ScheduledClassView;
import com.edusistem.core.assistant.domain.inputports.QueryPendingWorkUseCase;
import com.edusistem.core.assistant.domain.outputports.PendingWorkQueryPort;
import com.edusistem.core.assistant.domain.outputports.PendingWorkQueryPort.AttendanceTaken;
import com.edusistem.core.assistant.domain.vo.ClassRef;
import com.edusistem.core.assistant.domain.vo.PendingWork;
import com.edusistem.core.shared.domain.exceptions.InvalidRequestException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Arma los pendientes del profesor a partir de su horario y sus datos; no guarda nada. */
public class PendingWorkService implements QueryPendingWorkUseCase {

    static final int DEFAULT_LOOKBACK_DAYS = 7;
    static final int MAX_LOOKBACK_DAYS = 31;
    static final int DEFAULT_CLOSING_DAYS = 14;
    static final int MAX_CLOSING_DAYS = 60;
    /** Las evaluaciones vencidas de periodos que cerraron hace más de esto ya no se consideran pendientes. */
    static final int GRACE_AFTER_PERIOD_END_DAYS = 30;

    private final PendingWorkQueryPort query;
    private final QueryTeacherScheduleUseCase schedule;

    public PendingWorkService(PendingWorkQueryPort query, QueryTeacherScheduleUseCase schedule) {
        this.query = query;
        this.schedule = schedule;
    }

    @Override
    public PendingWork pending(Long teacherId, Integer attendanceLookbackDays, Integer closingWithinDays) {
        int lookback = bounded(attendanceLookbackDays, DEFAULT_LOOKBACK_DAYS, MAX_LOOKBACK_DAYS, "attendanceLookbackDays");
        int closing = bounded(closingWithinDays, DEFAULT_CLOSING_DAYS, MAX_CLOSING_DAYS, "closingWithinDays");
        // la hora actual en la zona del colegio la da la agenda
        ScheduleCalendar today = schedule.day(teacherId, null);
        LocalDateTime now = today.serverTime();
        LocalDate date = now.toLocalDate();

        List<PendingWork.MissingAttendance> missingAttendance = missingAttendance(teacherId, now, lookback);
        List<PendingWork.UngradedEvaluation> ungraded = query.findUngraded(teacherId, now,
                date.minusDays(GRACE_AFTER_PERIOD_END_DAYS)).stream()
                .sorted(Comparator.comparing(PendingWork.UngradedEvaluation::evaluationDate)).toList();
        Map<Long, Long> ungradedByClass = ungraded.stream().collect(Collectors.groupingBy(
                u -> u.classRef().teachingPeriodId(), Collectors.counting()));
        List<PendingWork.ClosingPeriod> closingPeriods = query.findClosingPeriods(teacherId, date, date.plusDays(closing))
                .stream().map(p -> new PendingWork.ClosingPeriod(p.classRef(), p.academicPeriodName(), p.endDate(),
                        p.daysLeft(), p.configurationComplete(), p.students(), p.studentsWithoutObservation(),
                        ungradedByClass.getOrDefault(p.classRef().teachingPeriodId(), 0L).intValue()))
                .sorted(Comparator.comparing(PendingWork.ClosingPeriod::endDate)).toList();
        return new PendingWork(now, missingAttendance, ungraded, query.findExamsToReview(teacherId), closingPeriods);
    }

    /** Clases del horario ya empezadas (hoy) o pasadas (días anteriores) sin asistencia registrada, más recientes primero. */
    private List<PendingWork.MissingAttendance> missingAttendance(Long teacherId, LocalDateTime now, int lookback) {
        LocalDate to = now.toLocalDate();
        LocalDate from = to.minusDays(lookback - 1L);
        ScheduleCalendar calendar = schedule.range(teacherId, from, to);
        Set<AttendanceTaken> taken = query.findAttendanceTaken(teacherId, from, to);
        List<PendingWork.MissingAttendance> result = new ArrayList<>();
        for (ScheduleCalendar.Day day : calendar.days()) {
            for (ScheduledClassView c : day.classes()) {
                boolean started = day.date().isBefore(to) || !c.startTime().isAfter(now.toLocalTime());
                if (started && !taken.contains(new AttendanceTaken(c.teachingPeriodId(), day.date()))) {
                    result.add(new PendingWork.MissingAttendance(new ClassRef(c.teachingPeriodId(), c.subjectName(),
                            c.gradeName(), c.groupName()), day.date(), c.startTime(), c.endTime()));
                }
            }
        }
        // un mismo día puede tener dos bloques de la misma clase: basta con un aviso
        Map<String, PendingWork.MissingAttendance> unique = new java.util.LinkedHashMap<>();
        result.stream().sorted(Comparator.comparing(PendingWork.MissingAttendance::date).reversed()
                        .thenComparing(PendingWork.MissingAttendance::startTime))
                .forEach(m -> unique.putIfAbsent(m.classRef().teachingPeriodId() + "|" + m.date(), m));
        return List.copyOf(unique.values());
    }

    private static int bounded(Integer value, int defaultValue, int max, String name) {
        if (value == null) {
            return defaultValue;
        }
        if (value < 1 || value > max) {
            throw new InvalidRequestException("INVALID_PARAMETER", name + " must be between 1 and " + max);
        }
        return value;
    }
}
