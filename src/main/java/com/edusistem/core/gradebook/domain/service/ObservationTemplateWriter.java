package com.edusistem.core.gradebook.domain.service;

import com.edusistem.core.gradebook.domain.vo.PerformanceSnapshot;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;

/**
 * Redacta un borrador de observación con reglas fijas a partir del desempeño (sin IA y sin enviar datos a ningún
 * servicio). El texto evita adjetivos con género para que sirva para cualquier estudiante.
 */
public final class ObservationTemplateWriter {

    public static final int MAX_LENGTH = 1000;
    private static final BigDecimal EXCELLENT = new BigDecimal("0.90");
    private static final BigDecimal HIGH = new BigDecimal("0.75");
    private static final BigDecimal DEFAULT_PASSING = new BigDecimal("0.60");
    private static final BigDecimal STRONG = new BigDecimal("0.85");
    private static final BigDecimal WEAK = new BigDecimal("0.60");
    private static final int ABSENCES_WORTH_MENTIONING = 3;

    private ObservationTemplateWriter() {
    }

    public static String write(String firstName, PerformanceSnapshot s) {
        StringBuilder text = new StringBuilder();
        String subject = s.subjectName();
        BigDecimal achievement = s.achievement();
        boolean below = Boolean.FALSE.equals(s.passing())
                || (s.passing() == null && achievement != null && achievement.compareTo(DEFAULT_PASSING) < 0);

        if (achievement == null) {
            text.append(firstName).append(" aún no tiene suficientes evaluaciones calificadas en ").append(subject)
                    .append(" para valorar su desempeño del periodo.");
        } else if (below) {
            text.append(firstName).append(" presenta dificultades para alcanzar los logros de ").append(subject)
                    .append(" en este periodo.");
        } else if (achievement.compareTo(EXCELLENT) >= 0) {
            text.append(firstName).append(" tuvo un desempeño sobresaliente en ").append(subject).append('.');
        } else if (achievement.compareTo(HIGH) >= 0) {
            text.append(firstName).append(" tuvo un buen desempeño en ").append(subject).append('.');
        } else {
            text.append(firstName).append(" alcanzó los logros básicos de ").append(subject).append('.');
        }

        List<PerformanceSnapshot.EvaluationResult> best = s.evaluations().stream()
                .filter(e -> e.achievement().compareTo(STRONG) >= 0)
                .sorted(Comparator.comparing(PerformanceSnapshot.EvaluationResult::achievement).reversed()).limit(2)
                .toList();
        if (!best.isEmpty()) {
            text.append(" Se destacó en ").append(join(best.stream().map(PerformanceSnapshot.EvaluationResult::name)
                    .toList())).append('.');
        }
        List<PerformanceSnapshot.EvaluationResult> weak = s.evaluations().stream()
                .filter(e -> e.achievement().compareTo(WEAK) < 0)
                .sorted(Comparator.comparing(PerformanceSnapshot.EvaluationResult::achievement)).limit(2).toList();
        if (!weak.isEmpty()) {
            text.append(" Debe reforzar lo trabajado en ").append(join(weak.stream()
                    .map(PerformanceSnapshot.EvaluationResult::name).toList())).append('.');
        }
        if (!s.missingEvaluations().isEmpty()) {
            int n = s.missingEvaluations().size();
            text.append(n == 1 ? " Tiene pendiente la entrega de " : " Tiene pendientes " + n + " entregas: ")
                    .append(join(s.missingEvaluations().stream().limit(3).toList()))
                    .append(n > 3 ? ", entre otras." : ".");
        }
        switch (s.trend()) {
            case IMPROVING -> text.append(" Su desempeño mejoró a lo largo del periodo.");
            case DECLINING -> text.append(" Su desempeño bajó en las últimas evaluaciones.");
            default -> {
            }
        }
        if (s.attendanceSessions() > 0) {
            if (s.absences() == 0) {
                text.append(" Asistió a todas las clases.");
            } else if (s.absences() >= ABSENCES_WORTH_MENTIONING) {
                text.append(" Registra ").append(s.absences()).append(" inasistencias, lo que afecta su proceso.");
            }
        }
        if (achievement != null) {
            if (below) {
                text.append(" Se recomienda acompañamiento en casa, repasar los temas vistos y presentar las actividades"
                        + " de refuerzo.");
            } else if (achievement.compareTo(EXCELLENT) >= 0) {
                text.append(" Se le anima a mantener este compromiso.");
            } else {
                text.append(" Se recomienda mantener la constancia y prepararse para las próximas evaluaciones.");
            }
        }
        String result = text.toString().trim();
        return result.length() <= MAX_LENGTH ? result : result.substring(0, MAX_LENGTH - 1).trim() + "…";
    }

    /** "A", "A y B", "A, B y C". */
    static String join(List<String> items) {
        if (items.size() == 1) {
            return items.get(0);
        }
        return String.join(", ", items.subList(0, items.size() - 1)) + " y " + items.get(items.size() - 1);
    }
}
