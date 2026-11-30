package com.edusistem.core.gradebook.application.use_case.service;

import com.edusistem.core.academic.domain.outputports.TeachingPeriodRepositoryPort;
import com.edusistem.core.academic.domain.vo.TeachingPeriodView;
import com.edusistem.core.audit.domain.enums.AuditAction;
import com.edusistem.core.audit.domain.inputports.RecordAuditUseCase;
import com.edusistem.core.audit.domain.vo.AuditTarget;
import com.edusistem.core.gradebook.application.use_case.dtos.GradebookCommands;
import com.edusistem.core.gradebook.application.use_case.dtos.GradebookCommands.DraftMode;
import com.edusistem.core.gradebook.domain.entity.StudentObservation;
import com.edusistem.core.gradebook.domain.inputports.DraftObservationsUseCase;
import com.edusistem.core.gradebook.domain.inputports.ManageStudentObservationUseCase;
import com.edusistem.core.gradebook.domain.inputports.QueryGradebookUseCase;
import com.edusistem.core.gradebook.domain.service.ObservationTemplateWriter;
import com.edusistem.core.gradebook.domain.service.PerformanceSnapshotBuilder;
import com.edusistem.core.gradebook.domain.vo.ObservationDraft;
import com.edusistem.core.gradebook.domain.vo.PerformanceSnapshot;
import com.edusistem.core.gradebook.domain.vo.StudentGradeReport;
import com.edusistem.core.shared.application.service.OwnershipGuard;
import com.edusistem.core.shared.application.transaction.UseCaseTransactional;
import com.edusistem.core.shared.domain.exceptions.DomainException;
import com.edusistem.core.shared.domain.exceptions.InvalidRequestException;
import com.edusistem.core.shared.domain.exceptions.ServiceUnavailableException;
import com.edusistem.core.shared.domain.outputports.TextGenerationPort;
import com.edusistem.core.student.domain.entity.Student;
import com.edusistem.core.student.domain.outputports.StudentRepositoryPort;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;

/**
 * Borradores de las observaciones del boletín. A la IA solo se le envía el desempeño sin datos personales (ni nombre,
 * ni código, ni comentarios libres); el nombre se pone después en el servidor. Sin IA (o si falla para un estudiante)
 * se redacta con plantillas. Nada se guarda hasta que el docente lo revisa y lo envía a {@link #saveAll}.
 */
public class ObservationDraftService implements DraftObservationsUseCase {

    static final int MAX_STUDENTS = 60;
    static final int PARALLEL_REQUESTS = 4;
    static final String NAME_PLACEHOLDER = "[NOMBRE]";

    static final String SYSTEM_PROMPT = """
            Ayudas a docentes de colegio en Colombia a redactar la observación del boletín de un estudiante en una \
            asignatura. Recibes solo datos de desempeño, sin datos personales.

            Escribe un párrafo en español de 3 a 5 oraciones y como máximo 600 caracteres que:
            - valore el desempeño general del periodo según los datos;
            - mencione una fortaleza concreta (una evaluación o categoría donde le fue bien), si la hay;
            - señale con respeto un aspecto por mejorar, las entregas pendientes o las inasistencias, si los hay;
            - cierre con una recomendación concreta y alcanzable.

            Reglas:
            - Básate solo en los datos. No inventes hechos, actitudes ni comportamientos que los datos no muestren.
            - Refiérete al estudiante como [NOMBRE] (una o dos veces) y nunca uses otro nombre.
            - Evita adjetivos o pronombres con género para referirte al estudiante (escribe "mostró compromiso", no \
            "fue muy aplicado").
            - No menciones porcentajes ni fracciones; puedes mencionar la nota del periodo si está.
            - No menciones que el texto fue generado ni hables de "los datos".
            """;

    private final QueryGradebookUseCase gradebook;
    private final ManageStudentObservationUseCase observations;
    private final TeachingPeriodRepositoryPort teachingPeriods;
    private final StudentRepositoryPort students;
    private final TextGenerationPort ai;
    private final OwnershipGuard guard;
    private final RecordAuditUseCase audit;
    private final Clock clock;
    private final ZoneId schoolZone;

    public ObservationDraftService(QueryGradebookUseCase gradebook, ManageStudentObservationUseCase observations,
                                   TeachingPeriodRepositoryPort teachingPeriods, StudentRepositoryPort students,
                                   TextGenerationPort ai, OwnershipGuard guard, RecordAuditUseCase audit, Clock clock,
                                   ZoneId schoolZone) {
        this.gradebook = gradebook;
        this.observations = observations;
        this.teachingPeriods = teachingPeriods;
        this.students = students;
        this.ai = ai;
        this.guard = guard;
        this.audit = audit;
        this.clock = clock;
        this.schoolZone = schoolZone;
    }

    /** Respuesta estructurada que se pide al modelo. */
    public record ObservationAnswer(String observation) {
    }

    private record Pending(Student student, StudentGradeReport report, PerformanceSnapshot snapshot) {
    }

    @Override
    public List<ObservationDraft> draft(GradebookCommands.DraftObservations command) {
        guard.requireTeachingPeriod(command.teacherId(), command.teachingPeriodId());
        DraftMode mode = command.mode() == null ? DraftMode.AUTO : command.mode();
        boolean useAi = switch (mode) {
            case TEMPLATE -> false;
            case AUTO -> ai.isAvailable();
            case AI -> {
                if (!ai.isAvailable()) {
                    throw new ServiceUnavailableException("AI_NOT_CONFIGURED",
                            "The AI assistant is not configured on this server; use mode TEMPLATE");
                }
                yield true;
            }
        };
        boolean close = "CLOSE".equalsIgnoreCase(command.tone());
        TeachingPeriodView period = teachingPeriods.findViewById(command.teachingPeriodId()).orElseThrow();
        LocalDateTime now = LocalDateTime.now(clock.withZone(schoolZone));

        List<Pending> pending = new ArrayList<>();
        for (Student student : selectStudents(period, command.studentIds())) {
            StudentGradeReport report = gradebook.studentReport(command.teacherId(), period.id(), student.getId());
            if (command.onlyMissing() && report.observation() != null) {
                continue;
            }
            pending.add(new Pending(student, report, PerformanceSnapshotBuilder.build(period.subjectName(), report, now)));
        }

        List<ObservationDraft> drafts = useAi ? withAi(pending, close) : pending.stream()
                .map(p -> draft(p, ObservationTemplateWriter.write(p.student().getFirstName(), p.snapshot()),
                        "TEMPLATE", null)).toList();
        long viaAi = drafts.stream().filter(d -> "AI".equals(d.source())).count();
        audit.success(command.teacherId(), AuditAction.EXPORT, AuditTarget.inTeachingPeriod("ObservationDrafts",
                period.id(), period.id(), "Borradores de observaciones " + period.label()),
                drafts.size() + " draft(s), " + viaAi + " with AI (no personal data sent)");
        return drafts;
    }

    @Override
    @UseCaseTransactional
    public List<StudentObservation> saveAll(GradebookCommands.SaveObservations command) {
        if (command.observations() == null || command.observations().isEmpty()
                || command.observations().size() > MAX_STUDENTS) {
            throw new InvalidRequestException("INVALID_OBSERVATIONS",
                    "Send between 1 and " + MAX_STUDENTS + " observations");
        }
        Set<Long> seen = new HashSet<>();
        List<StudentObservation> saved = new ArrayList<>();
        for (GradebookCommands.ObservationInput input : command.observations()) {
            if (input.studentId() == null || !seen.add(input.studentId())) {
                throw new InvalidRequestException("INVALID_OBSERVATIONS", "Each student must appear once");
            }
            StudentObservation observation = observations.save(new GradebookCommands.SaveObservation(
                    command.teacherId(), command.teachingPeriodId(), input.studentId(), input.text()));
            if (observation != null) {
                saved.add(observation);
            }
        }
        return saved;
    }

    private List<Student> selectStudents(TeachingPeriodView period, List<Long> studentIds) {
        List<Student> group = students.findActiveByGroupId(period.groupId());
        List<Student> selected;
        if (studentIds == null || studentIds.isEmpty()) {
            selected = group;
        } else {
            Set<Long> wanted = new LinkedHashSet<>(studentIds);
            selected = group.stream().filter(s -> wanted.contains(s.getId())).toList();
            if (selected.size() != wanted.size()) {
                throw new InvalidRequestException("STUDENT_NOT_IN_GROUP",
                        "Some students do not belong to the group of this class");
            }
        }
        if (selected.size() > MAX_STUDENTS) {
            throw new InvalidRequestException("TOO_MANY_STUDENTS",
                    "Draft at most " + MAX_STUDENTS + " observations at a time");
        }
        return selected;
    }

    /**
     * Una petición por estudiante, hasta {@link #PARALLEL_REQUESTS} a la vez. Si la IA falla para un estudiante se usa
     * la plantilla y se indica el motivo; si no está configurada, se corta todo.
     */
    private List<ObservationDraft> withAi(List<Pending> pending, boolean close) {
        Semaphore permits = new Semaphore(PARALLEL_REQUESTS);
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<ObservationDraft>> futures = new ArrayList<>();
            for (Pending p : pending) {
                futures.add(executor.submit(() -> {
                    permits.acquire();
                    try {
                        return draft(p, aiText(p, close), "AI", null);
                    } catch (DomainException e) {
                        if ("AI_NOT_CONFIGURED".equals(e.getCode())) {
                            throw e;
                        }
                        return draft(p, ObservationTemplateWriter.write(p.student().getFirstName(), p.snapshot()),
                                "TEMPLATE", e.getCode());
                    } finally {
                        permits.release();
                    }
                }));
            }
            List<ObservationDraft> drafts = new ArrayList<>();
            for (Future<ObservationDraft> f : futures) {
                drafts.add(f.get());
            }
            return drafts;
        } catch (ExecutionException e) {
            if (e.getCause() instanceof DomainException domain) {
                throw domain;
            }
            throw new ServiceUnavailableException("AI_UNAVAILABLE", "The AI assistant could not answer; try again later");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ServiceUnavailableException("AI_UNAVAILABLE", "The request was interrupted");
        }
    }

    private String aiText(Pending p, boolean close) {
        String user = (close ? "Tono: cercano y cálido, dirigido a la familia.\n" : "Tono: formal y respetuoso.\n")
                + describe(p.snapshot());
        String text = ai.generate(new TextGenerationPort.Request(SYSTEM_PROMPT, user, 2000), ObservationAnswer.class)
                .observation();
        if (text == null || text.isBlank()) {
            throw new ServiceUnavailableException("AI_UNAVAILABLE", "The AI assistant returned an empty answer");
        }
        String named = text.trim().replace(NAME_PLACEHOLDER, p.student().getFirstName());
        return named.length() <= ObservationTemplateWriter.MAX_LENGTH ? named
                : named.substring(0, ObservationTemplateWriter.MAX_LENGTH - 1).trim() + "…";
    }

    /** Los datos que recibe la IA: solo desempeño, sin nada que identifique al estudiante. */
    static String describe(PerformanceSnapshot s) {
        StringBuilder sb = new StringBuilder();
        sb.append("Asignatura: ").append(s.subjectName()).append('\n');
        if (s.periodGrade() != null) {
            sb.append("Nota del periodo: ").append(plain(s.periodGrade())).append(" en escala ").append(s.scaleLabel());
            if (s.passingGrade() != null) {
                sb.append(" (mínima para aprobar ").append(plain(s.passingGrade())).append(')');
            }
            sb.append('\n');
        }
        if (s.achievement() != null) {
            sb.append("Nivel de logro general: ").append(level(s.achievement())).append('\n');
        } else {
            sb.append("Aún no hay evaluaciones calificadas.\n");
        }
        if (s.passing() != null) {
            sb.append(s.passing() ? "Va aprobando.\n" : "Va reprobando.\n");
        }
        for (PerformanceSnapshot.CategoryResult c : s.categories()) {
            sb.append("Categoría ").append(c.name()).append(" (peso ").append(plain(c.weight())).append(" %): ")
                    .append(level(c.achievement())).append('\n');
        }
        if (!s.evaluations().isEmpty()) {
            sb.append("Evaluaciones calificadas, en orden:\n");
            for (PerformanceSnapshot.EvaluationResult e : s.evaluations()) {
                sb.append("- ").append(e.name()).append(" (").append(e.category()).append("): ")
                        .append(level(e.achievement())).append('\n');
            }
        }
        if (!s.missingEvaluations().isEmpty()) {
            sb.append("Entregas vencidas sin nota: ").append(String.join(", ", s.missingEvaluations())).append('\n');
        }
        if (s.attendanceSessions() > 0) {
            sb.append("Asistencia: ").append(s.absences()).append(" inasistencias sin excusa de ")
                    .append(s.attendanceSessions()).append(" clases\n");
        }
        sb.append("Tendencia: ").append(switch (s.trend()) {
            case IMPROVING -> "mejorando";
            case DECLINING -> "bajando";
            case STABLE -> "estable";
            case UNKNOWN -> "sin datos suficientes";
        }).append('\n');
        return sb.toString();
    }

    /** Nivel cualitativo de un logro 0..1 (a la IA no se le dan porcentajes para que no los copie). */
    private static String level(BigDecimal achievement) {
        double a = achievement.doubleValue();
        return a >= 0.9 ? "superior" : a >= 0.75 ? "alto" : a >= 0.6 ? "básico" : "bajo";
    }

    private static ObservationDraft draft(Pending p, String text, String source, String warning) {
        return new ObservationDraft(p.student().getId(), p.student().getStudentCode(), p.student().fullName(), text,
                source, p.report().observation() == null ? null : p.report().observation().getText(), warning);
    }

    private static String plain(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString().toLowerCase(Locale.ROOT);
    }
}
