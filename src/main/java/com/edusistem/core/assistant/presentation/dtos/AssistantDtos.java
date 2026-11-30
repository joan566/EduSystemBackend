package com.edusistem.core.assistant.presentation.dtos;

import com.edusistem.core.assistant.domain.vo.AtRiskReport;
import com.edusistem.core.assistant.domain.vo.ClassRef;
import com.edusistem.core.assistant.domain.vo.PendingWork;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

public final class AssistantDtos {

    private AssistantDtos() {
    }

    public record ClassResponse(Long teachingPeriodId, String subjectName, String gradeName, String groupName,
                                String label) {

        static ClassResponse from(ClassRef c) {
            return new ClassResponse(c.teachingPeriodId(), c.subjectName(), c.gradeName(), c.groupName(), c.label());
        }
    }

    public record MissingAttendanceResponse(ClassResponse classInfo, LocalDate date, LocalTime startTime,
                                            LocalTime endTime) {
    }

    public record UngradedEvaluationResponse(ClassResponse classInfo, String kind, Long evaluationId, Long activityId,
                                             Long examId, String name, LocalDateTime evaluationDate, int students,
                                             int graded, int missing) {
    }

    public record ExamReviewResponse(ClassResponse classInfo, Long examId, Long evaluationId, String name,
                                     int reviewRequired, int failed) {
    }

    public record ClosingPeriodResponse(ClassResponse classInfo, String academicPeriodName, LocalDate endDate,
                                        long daysLeft, boolean configurationComplete, int students,
                                        int studentsWithoutObservation, int evaluationsWithMissingGrades) {
    }

    /** {@code total}: número de avisos, para el contador del panel. */
    public record PendingWorkResponse(LocalDateTime generatedAt, int total,
                                      List<MissingAttendanceResponse> missingAttendance,
                                      List<UngradedEvaluationResponse> ungradedEvaluations,
                                      List<ExamReviewResponse> examsToReview,
                                      List<ClosingPeriodResponse> closingPeriods) {

        public static PendingWorkResponse from(PendingWork p) {
            var attendance = p.missingAttendance().stream().map(m -> new MissingAttendanceResponse(
                    ClassResponse.from(m.classRef()), m.date(), m.startTime(), m.endTime())).toList();
            var ungraded = p.ungradedEvaluations().stream().map(u -> new UngradedEvaluationResponse(
                    ClassResponse.from(u.classRef()), u.kind().name(), u.evaluationId(), u.activityId(), u.examId(),
                    u.name(), u.evaluationDate(), u.students(), u.graded(), u.missing())).toList();
            var reviews = p.examsToReview().stream().map(r -> new ExamReviewResponse(ClassResponse.from(r.classRef()),
                    r.examId(), r.evaluationId(), r.name(), r.reviewRequired(), r.failed())).toList();
            var closing = p.closingPeriods().stream().map(c -> new ClosingPeriodResponse(
                    ClassResponse.from(c.classRef()), c.academicPeriodName(), c.endDate(), c.daysLeft(),
                    c.configurationComplete(), c.students(), c.studentsWithoutObservation(),
                    c.evaluationsWithMissingGrades())).toList();
            return new PendingWorkResponse(p.generatedAt(),
                    attendance.size() + ungraded.size() + reviews.size() + closing.size(),
                    attendance, ungraded, reviews, closing);
        }
    }

    public record ReasonResponse(String code, String message) {
    }

    public record AtRiskStudentResponse(ClassResponse classInfo, Long studentId, String studentCode,
                                        String studentName, String severity, BigDecimal projectedGrade,
                                        BigDecimal passingGrade, BigDecimal previousGrade, int absences,
                                        int attendanceSessions, List<String> missingEvaluations,
                                        List<ReasonResponse> reasons) {
    }

    public record ThresholdsResponse(int absences, int missingEvaluations, BigDecimal gradeDrop,
                                     BigDecimal defaultPassingFraction) {
    }

    public record AtRiskResponse(LocalDate date, ThresholdsResponse thresholds, List<AtRiskStudentResponse> students,
                                 List<ClassResponse> classesWithoutConfiguration) {

        public static AtRiskResponse from(AtRiskReport r) {
            var t = r.thresholds();
            return new AtRiskResponse(r.date(), new ThresholdsResponse(t.absences(), t.missingEvaluations(),
                    t.gradeDrop(), t.defaultPassingFraction()), r.students().stream().map(s ->
                    new AtRiskStudentResponse(ClassResponse.from(s.classRef()), s.studentId(), s.studentCode(),
                            s.studentName(), s.severity().name(), s.projectedGrade(), s.passingGrade(),
                            s.previousGrade(), s.absences(), s.attendanceSessions(), s.missingEvaluations(),
                            s.reasons().stream().map(x -> new ReasonResponse(x.code().name(), x.message())).toList()))
                    .toList(), r.classesWithoutConfiguration().stream().map(ClassResponse::from).toList());
        }
    }
}
