package com.edusistem.core.activity.application.use_case.service;

import com.edusistem.core.academic.domain.outputports.TeachingPeriodRepositoryPort;
import com.edusistem.core.academic.domain.vo.TeachingPeriodView;
import com.edusistem.core.activity.application.use_case.dtos.ActivityCommands;
import com.edusistem.core.activity.domain.entity.Activity;
import com.edusistem.core.activity.domain.entity.ActivityGrade;
import com.edusistem.core.activity.domain.inputports.GradeActivityUseCase;
import com.edusistem.core.activity.domain.outputports.ActivityGradeRepositoryPort;
import com.edusistem.core.activity.domain.outputports.ActivityRepositoryPort;
import com.edusistem.core.activity.domain.service.PastedGradesParser;
import com.edusistem.core.activity.domain.vo.StudentGradeView;
import com.edusistem.core.audit.domain.enums.AuditAction;
import com.edusistem.core.audit.domain.inputports.RecordAuditUseCase;
import com.edusistem.core.audit.domain.vo.AuditTarget;
import com.edusistem.core.evaluation.domain.entity.Evaluation;
import com.edusistem.core.evaluation.domain.outputports.EvaluationRepositoryPort;
import com.edusistem.core.shared.application.service.OwnershipGuard;
import com.edusistem.core.shared.application.transaction.UseCaseTransactional;
import com.edusistem.core.shared.domain.exceptions.InvalidRequestException;
import com.edusistem.core.shared.domain.exceptions.ResourceNotFoundException;
import com.edusistem.core.student.domain.entity.Student;
import com.edusistem.core.student.domain.outputports.StudentGroupRepositoryPort;
import com.edusistem.core.student.domain.outputports.StudentRepositoryPort;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

public class ActivityGradeService implements GradeActivityUseCase {

    private final ActivityRepositoryPort activities;
    private final ActivityGradeRepositoryPort grades;
    private final EvaluationRepositoryPort evaluations;
    private final TeachingPeriodRepositoryPort teachingPeriods;
    private final StudentRepositoryPort students;
    private final StudentGroupRepositoryPort studentGroups;
    private final OwnershipGuard guard;
    private final RecordAuditUseCase audit;
    private final Clock clock;

    public ActivityGradeService(ActivityRepositoryPort activities, ActivityGradeRepositoryPort grades,
                                EvaluationRepositoryPort evaluations, TeachingPeriodRepositoryPort teachingPeriods,
                                StudentRepositoryPort students, StudentGroupRepositoryPort studentGroups,
                                OwnershipGuard guard, RecordAuditUseCase audit, Clock clock) {
        this.activities = activities;
        this.grades = grades;
        this.evaluations = evaluations;
        this.teachingPeriods = teachingPeriods;
        this.students = students;
        this.studentGroups = studentGroups;
        this.guard = guard;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    @UseCaseTransactional
    public List<StudentGradeView> recordGrades(ActivityCommands.RecordGrades command) {
        guard.requireActivity(command.teacherId(), command.activityId());
        if (command.grades() == null || command.grades().isEmpty()) {
            throw new InvalidRequestException("GRADES_REQUIRED", "At least one grade is required");
        }
        Activity activity = load(command.activityId());
        Evaluation evaluation = evaluationOf(activity);
        TeachingPeriodView period = periodOf(evaluation);
        Map<Long, ActivityGrade> existing = grades.findByActivityId(activity.getId()).stream()
                .collect(Collectors.toMap(ActivityGrade::getStudentId, Function.identity()));

        Set<Long> seen = new HashSet<>();
        LocalDateTime now = LocalDateTime.now(clock);
        List<ActivityGrade> toSave = new ArrayList<>();
        StringBuilder details = new StringBuilder();
        for (ActivityCommands.GradeInput input : command.grades()) {
            if (input.studentId() == null || !seen.add(input.studentId())) {
                throw new InvalidRequestException("INVALID_GRADES", "Each student must appear once with a valid studentId");
            }
            ActivityGrade.validateGrade(input.grade(), evaluation.getMaximumScore());
            if (!studentGroups.existsActive(input.studentId(), period.groupId())) {
                throw new InvalidRequestException("STUDENT_NOT_IN_GROUP",
                        "Student " + input.studentId() + " does not belong to the group of this activity");
            }
            ActivityGrade grade = existing.getOrDefault(input.studentId(),
                    ActivityGrade.builder().activityId(activity.getId()).studentId(input.studentId()).build());
            details.append(input.studentId()).append(": ").append(grade.getGrade()).append("->").append(input.grade()).append("; ");
            grade.setGrade(input.grade());
            grade.setComment(input.comment() == null || input.comment().isBlank() ? null : input.comment().trim());
            grade.setGradedAt(now);
            toSave.add(grade);
        }
        grades.saveAll(toSave);
        AuditTarget target = ActivityService.target(activity.getId(), evaluation);
        if (toSave.size() == 1) {
            String studentName = students.findById(toSave.get(0).getStudentId())
                    .map(s -> s.getFirstName() + " " + s.getLastName()).orElse(null);
            target = AuditTarget.inTeachingPeriod(target.entityType(), target.entityId(), target.teachingPeriodId(),
                    AuditTarget.label(evaluation.getName(), studentName));
        }
        audit.success(command.teacherId(), AuditAction.GRADE_UPDATED, target, details.toString());
        return listGrades(command.teacherId(), activity.getId());
    }

    @Override
    @UseCaseTransactional
    public List<StudentGradeView> bulkGrade(ActivityCommands.BulkGrade command) {
        List<StudentGradeView> current = listGrades(command.teacherId(), command.activityId());
        if (command.mode() == null) {
            throw new InvalidRequestException("INVALID_BULK_MODE", "mode is required");
        }
        String comment = command.comment() == null || command.comment().isBlank() ? null : command.comment().trim();
        List<ActivityCommands.GradeInput> inputs = new ArrayList<>();
        switch (command.mode()) {
            case FILL_MISSING -> {
                requireGrade(command.grade());
                current.stream().filter(v -> v.grade() == null).forEach(v ->
                        inputs.add(new ActivityCommands.GradeInput(v.studentId(), command.grade(), comment)));
            }
            case APPLY_TO_SELECTED -> {
                requireGrade(command.grade());
                if (command.studentIds() == null || command.studentIds().isEmpty()) {
                    throw new InvalidRequestException("STUDENTS_REQUIRED", "Select at least one student");
                }
                Map<Long, StudentGradeView> byId = current.stream()
                        .collect(Collectors.toMap(StudentGradeView::studentId, Function.identity()));
                for (Long id : new java.util.LinkedHashSet<>(command.studentIds())) {
                    StudentGradeView view = byId.get(id);
                    if (view == null) {
                        throw new InvalidRequestException("STUDENT_NOT_IN_GROUP",
                                "Student " + id + " does not belong to the group of this activity");
                    }
                    inputs.add(new ActivityCommands.GradeInput(id, command.grade(),
                            comment != null ? comment : view.comment()));
                }
            }
            case PASTE -> inputs.addAll(pastedInputs(command.pasted(), current, comment));
        }
        if (inputs.isEmpty()) {
            return current;
        }
        return recordGrades(new ActivityCommands.RecordGrades(command.teacherId(), command.activityId(), inputs));
    }

    private List<ActivityCommands.GradeInput> pastedInputs(String pasted, List<StudentGradeView> current,
                                                           String comment) {
        PastedGradesParser.Result parsed = PastedGradesParser.parse(pasted);
        List<ActivityCommands.GradeInput> inputs = new ArrayList<>();
        if (!parsed.keyed()) {
            if (parsed.lines().size() != current.size()) {
                throw new InvalidRequestException("PASTE_COUNT_MISMATCH", "You pasted " + parsed.lines().size()
                        + " line(s) but the group has " + current.size() + " student(s); paste one line per student"
                        + " in the order of the list, or two columns (code and grade)");
            }
            for (int i = 0; i < current.size(); i++) {
                PastedGradesParser.Line line = parsed.lines().get(i);
                if (line.grade() != null) {
                    StudentGradeView view = current.get(i);
                    inputs.add(new ActivityCommands.GradeInput(view.studentId(), line.grade(),
                            comment != null ? comment : view.comment()));
                }
            }
            return inputs;
        }
        Map<String, StudentGradeView> byKey = new java.util.HashMap<>();
        for (StudentGradeView view : current) {
            byKey.put(normalize(view.studentCode()), view);
            students.findById(view.studentId()).map(Student::getIdentificationNumber)
                    .filter(n -> n != null && !n.isBlank()).ifPresent(n -> byKey.putIfAbsent(normalize(n), view));
        }
        Set<Long> seen = new HashSet<>();
        for (PastedGradesParser.Line line : parsed.lines()) {
            StudentGradeView view = byKey.get(normalize(line.key()));
            if (view == null) {
                throw new InvalidRequestException("PASTE_UNKNOWN_STUDENT", "Line " + line.lineNumber()
                        + ": no student of the group has code or document \"" + line.key() + "\"");
            }
            if (!seen.add(view.studentId())) {
                throw new InvalidRequestException("PASTE_DUPLICATE_STUDENT", "Line " + line.lineNumber()
                        + ": student \"" + line.key() + "\" appears more than once");
            }
            if (line.grade() != null) {
                inputs.add(new ActivityCommands.GradeInput(view.studentId(), line.grade(),
                        comment != null ? comment : view.comment()));
            }
        }
        return inputs;
    }

    private static String normalize(String key) {
        return key.trim().toUpperCase(java.util.Locale.ROOT);
    }

    private static void requireGrade(BigDecimal grade) {
        if (grade == null) {
            throw new InvalidRequestException("GRADE_REQUIRED", "grade is required");
        }
    }

    @Override
    public List<StudentGradeView> listGrades(Long teacherId, Long activityId) {
        guard.requireActivity(teacherId, activityId);
        Activity activity = load(activityId);
        TeachingPeriodView period = periodOf(evaluationOf(activity));
        Map<Long, ActivityGrade> byStudent = grades.findByActivityId(activityId).stream()
                .collect(Collectors.toMap(ActivityGrade::getStudentId, Function.identity()));
        List<StudentGradeView> views = new ArrayList<>();
        for (Student s : students.findActiveByGroupId(period.groupId())) {
            ActivityGrade g = byStudent.get(s.getId());
            views.add(new StudentGradeView(s.getId(), s.getStudentCode(), s.fullName(),
                    g == null ? null : g.getGrade(), g == null ? null : g.getComment(), g == null ? null : g.getGradedAt()));
        }
        return views;
    }

    private Activity load(Long activityId) {
        return activities.findById(activityId).orElseThrow(() -> ResourceNotFoundException.of("Activity", activityId));
    }

    private Evaluation evaluationOf(Activity activity) {
        return evaluations.findById(activity.getEvaluationId())
                .orElseThrow(() -> ResourceNotFoundException.of("Evaluation", activity.getEvaluationId()));
    }

    private TeachingPeriodView periodOf(Evaluation evaluation) {
        return teachingPeriods.findViewById(evaluation.getTeachingPeriodId())
                .orElseThrow(() -> ResourceNotFoundException.of("TeachingPeriod", evaluation.getTeachingPeriodId()));
    }
}
