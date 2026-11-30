package com.edusistem.core.assistant.infrastructure.adapter;

import com.edusistem.core.assistant.domain.outputports.PendingWorkQueryPort;
import com.edusistem.core.assistant.domain.vo.ClassRef;
import com.edusistem.core.assistant.domain.vo.PendingWork;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
public class PendingWorkQueryAdapter implements PendingWorkQueryPort {

    /** Clase activa del profesor con sus nombres; los alias tp, ta, ap se usan en las consultas. */
    private static final String CLASS_JOINS = """
            join teaching_assignments ta on ta.id = tp.teaching_assignment_id and ta.active and ta.teacher_id = :teacher
            join academic_periods ap on ap.id = tp.academic_period_id
            join groups g on g.id = ta.group_id
            join grades gr on gr.id = g.grade_id
            join subjects sub on sub.id = ta.subject_id
            """;
    private static final String CLASS_COLUMNS = " tp.id, sub.name, gr.name, g.name";
    private static final String ACTIVE_STUDENTS =
            "(select count(*) from student_groups sg where sg.group_id = ta.group_id and sg.active)";

    private static final String UNGRADED_SQL = "select * from (select " + CLASS_COLUMNS + """
            , 'ACTIVITY', e.id, a.id, cast(null as bigint), e.name, e.evaluation_date,
                   """ + ACTIVE_STUDENTS + """
             as students,
                   (select count(*) from activity_grades ag
                    join student_groups sg on sg.student_id = ag.student_id and sg.active
                    where ag.activity_id = a.id and sg.group_id = ta.group_id) as graded
            from evaluations e
            join activities a on a.evaluation_id = e.id
            join teaching_periods tp on tp.id = e.teaching_period_id
            """ + CLASS_JOINS + """
            where e.evaluation_date <= :dueBy and ap.end_date >= :endsAfter
            union all
            select """ + CLASS_COLUMNS + """
            , 'EXAM', e.id, cast(null as bigint), x.id, e.name, e.evaluation_date,
                   """ + ACTIVE_STUDENTS + """
            ,
                   (select count(*) from exam_submissions es
                    join student_groups sg on sg.student_id = es.student_id and sg.active
                    where es.exam_id = x.id and sg.group_id = ta.group_id)
            from evaluations e
            join exams x on x.evaluation_id = e.id
            join teaching_periods tp on tp.id = e.teaching_period_id
            """ + CLASS_JOINS + """
            where e.evaluation_date <= :dueBy and ap.end_date >= :endsAfter) pending
            where pending.students > pending.graded
            """;

    private static final String ATTENDANCE_SQL = """
            select distinct tp.id, s.session_date
            from attendance_sessions s
            join evaluations e on e.id = s.evaluation_id
            join teaching_periods tp on tp.id = e.teaching_period_id
            join teaching_assignments ta on ta.id = tp.teaching_assignment_id and ta.teacher_id = :teacher
            where s.session_date between :from and :to
              and exists (select 1 from attendance_records r where r.attendance_session_id = s.id)
            """;

    private static final String REVIEW_SQL = "select " + CLASS_COLUMNS + """
            , x.id, e.id, e.name,
                   count(*) filter (where es.status = 'REVIEW_REQUIRED'),
                   count(*) filter (where es.status = 'FAILED')
            from exam_submissions es
            join exams x on x.id = es.exam_id
            join evaluations e on e.id = x.evaluation_id
            join teaching_periods tp on tp.id = e.teaching_period_id
            """ + CLASS_JOINS + """
            join student_groups sg on sg.student_id = es.student_id and sg.group_id = ta.group_id and sg.active
            where es.status in ('REVIEW_REQUIRED', 'FAILED')
            group by tp.id, sub.name, gr.name, g.name, x.id, e.id, e.name
            order by e.name
            """;

    private static final String CLOSING_SQL = "select " + CLASS_COLUMNS + """
            , ap.name, ap.end_date,
                   coalesce((select sum(w.weight) from grading_configurations gc
                             join grading_weights w on w.grading_configuration_id = gc.id
                             where gc.teaching_period_id = tp.id), 0),
                   """ + ACTIVE_STUDENTS + """
            ,
                   (select count(*) from student_groups sg where sg.group_id = ta.group_id and sg.active
                      and not exists (select 1 from student_observations o
                                      where o.teaching_period_id = tp.id and o.student_id = sg.student_id))
            from teaching_periods tp
            """ + CLASS_JOINS + """
            where ap.end_date between :from and :to
            """;

    @PersistenceContext
    private EntityManager em;

    @Override
    @SuppressWarnings("unchecked")
    public List<PendingWork.UngradedEvaluation> findUngraded(Long teacherId, LocalDateTime dueBy,
                                                             LocalDate periodEndsOnOrAfter) {
        List<Object[]> rows = em.createNativeQuery(UNGRADED_SQL).setParameter("teacher", teacherId)
                .setParameter("dueBy", dueBy).setParameter("endsAfter", periodEndsOnOrAfter).getResultList();
        return rows.stream().map(r -> new PendingWork.UngradedEvaluation(classRef(r),
                PendingWork.EvaluationKind.valueOf((String) r[4]), id(r[5]), id(r[6]), id(r[7]), (String) r[8],
                time(r[9]), number(r[10]), number(r[11]))).toList();
    }

    @Override
    @SuppressWarnings("unchecked")
    public Set<AttendanceTaken> findAttendanceTaken(Long teacherId, LocalDate from, LocalDate to) {
        List<Object[]> rows = em.createNativeQuery(ATTENDANCE_SQL).setParameter("teacher", teacherId)
                .setParameter("from", from).setParameter("to", to).getResultList();
        Set<AttendanceTaken> result = new HashSet<>();
        rows.forEach(r -> result.add(new AttendanceTaken(id(r[0]), date(r[1]))));
        return result;
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<PendingWork.ExamReview> findExamsToReview(Long teacherId) {
        List<Object[]> rows = em.createNativeQuery(REVIEW_SQL).setParameter("teacher", teacherId).getResultList();
        return rows.stream().map(r -> new PendingWork.ExamReview(classRef(r), id(r[4]), id(r[5]), (String) r[6],
                number(r[7]), number(r[8]))).toList();
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<PendingWork.ClosingPeriod> findClosingPeriods(Long teacherId, LocalDate from, LocalDate to) {
        List<Object[]> rows = em.createNativeQuery(CLOSING_SQL).setParameter("teacher", teacherId)
                .setParameter("from", from).setParameter("to", to).getResultList();
        return rows.stream().map(r -> {
            LocalDate end = date(r[5]);
            return new PendingWork.ClosingPeriod(classRef(r), (String) r[4], end, ChronoUnit.DAYS.between(from, end),
                    ((BigDecimal) r[6]).compareTo(new BigDecimal("100")) == 0, number(r[7]), number(r[8]), 0);
        }).toList();
    }

    private static ClassRef classRef(Object[] r) {
        return new ClassRef(id(r[0]), (String) r[1], (String) r[2], (String) r[3]);
    }

    private static Long id(Object value) {
        return value == null ? null : ((Number) value).longValue();
    }

    private static int number(Object value) {
        return value == null ? 0 : ((Number) value).intValue();
    }

    private static LocalDateTime time(Object value) {
        if (value == null) {
            return null;
        }
        return value instanceof Timestamp t ? t.toLocalDateTime() : (LocalDateTime) value;
    }

    private static LocalDate date(Object value) {
        return value instanceof Date d ? d.toLocalDate() : (LocalDate) value;
    }
}
