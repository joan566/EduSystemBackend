package com.edusistem.core.attendance.application.use_case.service;

import com.edusistem.core.academic.domain.outputports.TeachingPeriodRepositoryPort;
import com.edusistem.core.academic.domain.vo.TeachingPeriodView;
import com.edusistem.core.attendance.application.use_case.dtos.AttendanceCommands;
import com.edusistem.core.attendance.domain.entity.AttendanceRecord;
import com.edusistem.core.attendance.domain.entity.AttendanceSession;
import com.edusistem.core.attendance.domain.enums.AttendanceStatus;
import com.edusistem.core.attendance.domain.inputports.ManageAttendanceUseCase;
import com.edusistem.core.attendance.domain.outputports.AttendanceRecordRepositoryPort;
import com.edusistem.core.attendance.domain.outputports.AttendanceSessionRepositoryPort;
import com.edusistem.core.attendance.domain.vo.AttendanceSessionDetails;
import com.edusistem.core.attendance.domain.vo.AttendanceSessionView;
import com.edusistem.core.attendance.domain.vo.StudentAttendanceView;
import com.edusistem.core.audit.domain.enums.AuditAction;
import com.edusistem.core.audit.domain.inputports.RecordAuditUseCase;
import com.edusistem.core.audit.domain.vo.AuditTarget;
import com.edusistem.core.evaluation.application.use_case.dtos.EvaluationCommands;
import com.edusistem.core.evaluation.domain.entity.Evaluation;
import com.edusistem.core.evaluation.domain.enums.EvaluationCategoryCode;
import com.edusistem.core.evaluation.domain.inputports.CreateEvaluationUseCase;
import com.edusistem.core.evaluation.domain.outputports.EvaluationRepositoryPort;
import com.edusistem.core.shared.application.service.OwnershipGuard;
import com.edusistem.core.shared.application.transaction.UseCaseTransactional;
import com.edusistem.core.shared.domain.exceptions.ConflictException;
import com.edusistem.core.shared.domain.exceptions.InvalidRequestException;
import com.edusistem.core.shared.domain.exceptions.ResourceNotFoundException;
import com.edusistem.core.shared.domain.vo.PageQuery;
import com.edusistem.core.shared.domain.vo.PageResult;
import com.edusistem.core.student.domain.entity.Student;
import com.edusistem.core.student.domain.outputports.StudentGroupRepositoryPort;
import com.edusistem.core.student.domain.outputports.StudentRepositoryPort;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

public class AttendanceService implements ManageAttendanceUseCase {

    private final AttendanceSessionRepositoryPort sessions;
    private final AttendanceRecordRepositoryPort records;
    private final EvaluationRepositoryPort evaluations;
    private final CreateEvaluationUseCase createEvaluation;
    private final TeachingPeriodRepositoryPort teachingPeriods;
    private final StudentRepositoryPort students;
    private final StudentGroupRepositoryPort studentGroups;
    private final OwnershipGuard guard;
    private final RecordAuditUseCase audit;

    public AttendanceService(AttendanceSessionRepositoryPort sessions, AttendanceRecordRepositoryPort records,
                             EvaluationRepositoryPort evaluations, CreateEvaluationUseCase createEvaluation,
                             TeachingPeriodRepositoryPort teachingPeriods, StudentRepositoryPort students,
                             StudentGroupRepositoryPort studentGroups, OwnershipGuard guard, RecordAuditUseCase audit) {
        this.sessions = sessions;
        this.records = records;
        this.evaluations = evaluations;
        this.createEvaluation = createEvaluation;
        this.teachingPeriods = teachingPeriods;
        this.students = students;
        this.studentGroups = studentGroups;
        this.guard = guard;
        this.audit = audit;
    }

    @Override
    @UseCaseTransactional
    public AttendanceSessionView createSession(AttendanceCommands.CreateSession command) {
        if (command.sessionDate() == null) {
            throw new InvalidRequestException("INVALID_SESSION_DATE", "sessionDate is required");
        }
        String name = command.name() == null || command.name().isBlank() ? "Asistencia " + command.sessionDate()
                : command.name();
        BigDecimal max = command.maximumScore() != null ? command.maximumScore() : BigDecimal.ONE;
        Evaluation evaluation = createEvaluation.create(new EvaluationCommands.Create(command.teacherId(),
                command.teachingPeriodId(), EvaluationCategoryCode.ATTENDANCE, name, null,
                command.sessionDate().atStartOfDay(), max));
        AttendanceSession saved = sessions.save(AttendanceSession.builder().evaluationId(evaluation.getId())
                .sessionDate(command.sessionDate()).build());
        audit.success(command.teacherId(), AuditAction.CREATE,
                target(saved.getId(), evaluation.getTeachingPeriodId(), evaluation.getName()), name);
        return sessions.findViewById(saved.getId()).orElseThrow();
    }

    @Override
    public AttendanceSessionDetails get(Long teacherId, Long sessionId) {
        guard.requireAttendanceSession(teacherId, sessionId);
        return details(sessionId);
    }

    @Override
    @UseCaseTransactional
    public AttendanceSessionDetails recordAttendance(AttendanceCommands.RecordAttendance command) {
        guard.requireAttendanceSession(command.teacherId(), command.sessionId());
        if (command.records() == null || command.records().isEmpty()) {
            throw new InvalidRequestException("RECORDS_REQUIRED", "At least one attendance record is required");
        }
        AttendanceSessionView session = sessions.findViewById(command.sessionId())
                .orElseThrow(() -> ResourceNotFoundException.of("AttendanceSession", command.sessionId()));
        TeachingPeriodView period = teachingPeriods.findViewById(session.teachingPeriodId()).orElseThrow();
        Map<Long, AttendanceRecord> existing = records.findBySessionId(session.sessionId()).stream()
                .collect(Collectors.toMap(AttendanceRecord::getStudentId, Function.identity()));

        Set<Long> seen = new HashSet<>();
        List<AttendanceRecord> toSave = new ArrayList<>();
        for (AttendanceCommands.RecordInput input : command.records()) {
            if (input.studentId() == null || input.status() == null || !seen.add(input.studentId())) {
                throw new InvalidRequestException("INVALID_RECORDS",
                        "Each student must appear once with a studentId and a status");
            }
            if (!studentGroups.existsActive(input.studentId(), period.groupId())) {
                throw new InvalidRequestException("STUDENT_NOT_IN_GROUP",
                        "Student " + input.studentId() + " does not belong to the group of this session");
            }
            AttendanceRecord record = existing.getOrDefault(input.studentId(), AttendanceRecord.builder()
                    .attendanceSessionId(session.sessionId()).studentId(input.studentId()).build());
            record.setStatus(input.status());
            record.setObservation(input.observation() == null || input.observation().isBlank() ? null
                    : input.observation().trim());
            toSave.add(record);
        }
        records.saveAll(toSave);
        audit.success(command.teacherId(), AuditAction.UPDATE,
                target(session.sessionId(), session.teachingPeriodId(), session.name()),
                toSave.size() + " record(s) saved");
        return details(session.sessionId());
    }

    @Override
    @UseCaseTransactional
    public AttendanceSessionDetails quickRecord(AttendanceCommands.QuickRecord command) {
        guard.requireTeachingPeriod(command.teacherId(), command.teachingPeriodId());
        if (command.sessionDate() == null) {
            throw new InvalidRequestException("INVALID_SESSION_DATE", "sessionDate is required");
        }
        AttendanceStatus fallback = command.defaultStatus() != null ? command.defaultStatus() : AttendanceStatus.PRESENT;
        TeachingPeriodView period = teachingPeriods.findViewById(command.teachingPeriodId()).orElseThrow();
        List<Student> group = students.findActiveByGroupId(period.groupId());
        if (group.isEmpty()) {
            throw new InvalidRequestException("GROUP_HAS_NO_STUDENTS", "The group has no active students");
        }

        Long sessionId = sessions.findLatestViewByTeachingPeriodIdAndDate(command.teachingPeriodId(),
                        command.sessionDate()).map(AttendanceSessionView::sessionId)
                .orElseGet(() -> createSession(new AttendanceCommands.CreateSession(command.teacherId(),
                        command.teachingPeriodId(), command.sessionDate(), null, null)).sessionId());
        Set<Long> alreadyRecorded = records.findBySessionId(sessionId).stream()
                .map(AttendanceRecord::getStudentId).collect(Collectors.toSet());
        Map<Long, AttendanceRecord> previous = !command.copyFromPrevious() ? Map.of()
                : sessions.findLatestViewBefore(command.teachingPeriodId(), command.sessionDate())
                .map(s -> records.findBySessionId(s.sessionId()).stream()
                        .collect(Collectors.toMap(AttendanceRecord::getStudentId, Function.identity())))
                .orElse(Map.of());
        Map<Long, AttendanceCommands.RecordInput> exceptions = new java.util.HashMap<>();
        for (AttendanceCommands.RecordInput input : command.exceptions() == null
                ? List.<AttendanceCommands.RecordInput>of() : command.exceptions()) {
            if (input.studentId() == null || input.status() == null
                    || exceptions.put(input.studentId(), input) != null) {
                throw new InvalidRequestException("INVALID_RECORDS",
                        "Each exception must appear once with a studentId and a status");
            }
        }

        List<AttendanceCommands.RecordInput> toRecord = new ArrayList<>();
        Set<Long> groupIds = new HashSet<>();
        for (Student s : group) {
            groupIds.add(s.getId());
            AttendanceCommands.RecordInput exception = exceptions.get(s.getId());
            if (exception != null) {
                toRecord.add(exception);
            } else if (!alreadyRecorded.contains(s.getId())) {
                AttendanceRecord before = previous.get(s.getId());
                toRecord.add(new AttendanceCommands.RecordInput(s.getId(),
                        before != null ? before.getStatus() : fallback, null));
            }
        }
        for (Long id : exceptions.keySet()) {
            if (!groupIds.contains(id)) {
                throw new InvalidRequestException("STUDENT_NOT_IN_GROUP",
                        "Student " + id + " does not belong to the group of this session");
            }
        }
        if (toRecord.isEmpty()) {
            return details(sessionId);
        }
        return recordAttendance(new AttendanceCommands.RecordAttendance(command.teacherId(), sessionId, toRecord));
    }

    @Override
    @UseCaseTransactional
    public void delete(Long teacherId, Long sessionId) {
        guard.requireAttendanceSession(teacherId, sessionId);
        AttendanceSession session = sessions.findById(sessionId)
                .orElseThrow(() -> ResourceNotFoundException.of("AttendanceSession", sessionId));
        if (records.existsBySessionId(sessionId)) {
            throw new ConflictException("ATTENDANCE_SESSION_HAS_RECORDS",
                    "The session has attendance records and cannot be deleted");
        }
        Evaluation evaluation = evaluations.findById(session.getEvaluationId())
                .orElseThrow(() -> ResourceNotFoundException.of("Evaluation", session.getEvaluationId()));
        sessions.deleteById(sessionId);
        evaluations.deleteById(session.getEvaluationId());
        audit.success(teacherId, AuditAction.DELETE,
                target(sessionId, evaluation.getTeachingPeriodId(), evaluation.getName()), evaluation.getName());
    }

    @Override
    public AttendanceSessionDetails getDay(Long teacherId, Long teachingPeriodId, LocalDate date) {
        guard.requireTeachingPeriod(teacherId, teachingPeriodId);
        if (date == null) {
            throw new InvalidRequestException("INVALID_SESSION_DATE", "date is required");
        }
        var session = sessions.findLatestViewByTeachingPeriodIdAndDate(teachingPeriodId, date);
        if (session.isPresent()) {
            return details(session.get().sessionId());
        }
        TeachingPeriodView period = teachingPeriods.findViewById(teachingPeriodId).orElseThrow();
        List<StudentAttendanceView> views = students.findActiveByGroupId(period.groupId()).stream()
                .map(s -> new StudentAttendanceView(s.getId(), s.getStudentCode(), s.fullName(), null, null))
                .toList();
        return new AttendanceSessionDetails(null, views);
    }

    @Override
    public PageResult<AttendanceSessionView> search(Long teacherId, Long teachingPeriodId, PageQuery page) {
        guard.requireTeachingPeriod(teacherId, teachingPeriodId);
        return sessions.findViewsByTeachingPeriodId(teachingPeriodId, page);
    }

    private static AuditTarget target(Long sessionId, Long teachingPeriodId, String name) {
        return AuditTarget.inTeachingPeriod("AttendanceSession", sessionId, teachingPeriodId, name);
    }

    private AttendanceSessionDetails details(Long sessionId) {
        AttendanceSessionView session = sessions.findViewById(sessionId)
                .orElseThrow(() -> ResourceNotFoundException.of("AttendanceSession", sessionId));
        TeachingPeriodView period = teachingPeriods.findViewById(session.teachingPeriodId()).orElseThrow();
        Map<Long, AttendanceRecord> byStudent = records.findBySessionId(sessionId).stream()
                .collect(Collectors.toMap(AttendanceRecord::getStudentId, Function.identity()));
        List<StudentAttendanceView> views = new ArrayList<>();
        for (Student s : students.findActiveByGroupId(period.groupId())) {
            AttendanceRecord r = byStudent.get(s.getId());
            views.add(new StudentAttendanceView(s.getId(), s.getStudentCode(), s.fullName(),
                    r == null ? null : r.getStatus(), r == null ? null : r.getObservation()));
        }
        return new AttendanceSessionDetails(session, views);
    }
}
