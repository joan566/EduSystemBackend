package com.edusistem.core.gradebook.application.use_case.service;

import com.edusistem.core.academic.domain.outputports.TeachingPeriodRepositoryPort;
import com.edusistem.core.academic.domain.vo.TeachingPeriodView;
import com.edusistem.core.activity.domain.inputports.ManageActivityUseCase;
import com.edusistem.core.audit.domain.enums.AuditAction;
import com.edusistem.core.audit.domain.inputports.RecordAuditUseCase;
import com.edusistem.core.audit.domain.vo.AuditTarget;
import com.edusistem.core.evaluation.domain.entity.Evaluation;
import com.edusistem.core.evaluation.domain.outputports.EvaluationRepositoryPort;
import com.edusistem.core.gradebook.domain.inputports.DraftRubricUseCase;
import com.edusistem.core.gradebook.domain.outputports.GradebookQueryPort;
import com.edusistem.core.gradebook.domain.service.WeightNormalizer;
import com.edusistem.core.gradebook.domain.vo.EvaluationType;
import com.edusistem.core.gradebook.domain.vo.RubricCriterionDraft;
import com.edusistem.core.shared.application.service.OwnershipGuard;
import com.edusistem.core.shared.domain.exceptions.ConflictException;
import com.edusistem.core.shared.domain.exceptions.InvalidRequestException;
import com.edusistem.core.shared.domain.exceptions.ResourceNotFoundException;
import com.edusistem.core.shared.domain.exceptions.ServiceUnavailableException;
import com.edusistem.core.shared.domain.outputports.TextGenerationPort;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** Criterios de rúbrica propuestos por la IA a partir de la descripción de la actividad. */
public class RubricDraftService implements DraftRubricUseCase {

    static final int MIN_CRITERIA = 2;
    static final int MAX_CRITERIA = 8;

    static final String SYSTEM_PROMPT = """
            Ayudas a docentes de colegio en Colombia a armar rúbricas de evaluación en español. Para la actividad \
            descrita, propones criterios observables y distintos entre sí, cada uno con un nombre corto (máximo 80 \
            caracteres), un peso entero según su importancia (los pesos deben sumar 100) y una descripción de una o \
            dos oraciones de lo que se espera en el nivel más alto. Ajusta los criterios al tipo de actividad, la \
            asignatura y el grado. No incluyas criterios de puntualidad ni de presentación personal salvo que la \
            actividad lo pida.
            """;

    private final GradebookQueryPort query;
    private final EvaluationRepositoryPort evaluations;
    private final TeachingPeriodRepositoryPort teachingPeriods;
    private final ManageActivityUseCase activities;
    private final TextGenerationPort ai;
    private final OwnershipGuard guard;
    private final RecordAuditUseCase audit;

    public RubricDraftService(GradebookQueryPort query, EvaluationRepositoryPort evaluations,
                              TeachingPeriodRepositoryPort teachingPeriods, ManageActivityUseCase activities,
                              TextGenerationPort ai, OwnershipGuard guard, RecordAuditUseCase audit) {
        this.query = query;
        this.evaluations = evaluations;
        this.teachingPeriods = teachingPeriods;
        this.activities = activities;
        this.ai = ai;
        this.guard = guard;
        this.audit = audit;
    }

    /** Respuesta estructurada que se pide al modelo. */
    public record RubricAnswer(List<Criterion> criteria) {
    }

    public record Criterion(String name, int weight, String description) {
    }

    @Override
    public List<RubricCriterionDraft> draft(Long teacherId, Long evaluationId, int criteriaCount, String instructions) {
        guard.requireEvaluation(teacherId, evaluationId);
        if (criteriaCount < MIN_CRITERIA || criteriaCount > MAX_CRITERIA) {
            throw new InvalidRequestException("INVALID_RUBRIC",
                    "criteriaCount must be between " + MIN_CRITERIA + " and " + MAX_CRITERIA);
        }
        var kind = query.findKind(evaluationId).orElseThrow(() -> ResourceNotFoundException.of("Evaluation", evaluationId));
        if (kind.type() != EvaluationType.ACTIVITY) {
            throw new ConflictException("RUBRIC_NOT_SUPPORTED", "Only activities can be graded with a rubric");
        }
        Evaluation evaluation = evaluations.findById(evaluationId).orElseThrow();
        TeachingPeriodView period = teachingPeriods.findViewById(evaluation.getTeachingPeriodId()).orElseThrow();
        String activityType = activities.get(teacherId, kind.activityId()).activityType();

        StringBuilder user = new StringBuilder();
        user.append("Actividad: ").append(evaluation.getName()).append('\n');
        if (activityType != null) {
            user.append("Tipo: ").append(activityType).append('\n');
        }
        if (evaluation.getDescription() != null) {
            user.append("Descripción: ").append(evaluation.getDescription()).append('\n');
        }
        user.append("Asignatura: ").append(period.subjectName()).append('\n');
        user.append("Grado: ").append(period.gradeName()).append('\n');
        user.append("Número de criterios: ").append(criteriaCount).append('\n');
        if (instructions != null && !instructions.isBlank()) {
            user.append("Indicaciones del docente: ").append(instructions.trim()).append('\n');
        }
        RubricAnswer answer = ai.generate(new TextGenerationPort.Request(SYSTEM_PROMPT, user.toString(), 4000),
                RubricAnswer.class);

        List<Criterion> criteria = answer == null || answer.criteria() == null ? List.of() : answer.criteria().stream()
                .filter(c -> c != null && c.name() != null && !c.name().isBlank()).limit(criteriaCount).toList();
        if (criteria.size() < MIN_CRITERIA) {
            throw new ServiceUnavailableException("AI_UNAVAILABLE", "The AI assistant returned an incomplete rubric");
        }
        List<BigDecimal> weights = WeightNormalizer.toHundred(criteria.stream().map(Criterion::weight).toList());
        List<RubricCriterionDraft> drafts = new ArrayList<>();
        for (int i = 0; i < criteria.size(); i++) {
            Criterion c = criteria.get(i);
            String name = c.name().trim();
            drafts.add(new RubricCriterionDraft(name.length() > 150 ? name.substring(0, 150).trim() : name,
                    weights.get(i), c.description() == null ? null : c.description().trim()));
        }
        audit.success(teacherId, AuditAction.CREATE, AuditTarget.inTeachingPeriod("RubricDraft", evaluationId,
                period.id(), AuditTarget.label("Rúbrica con IA", evaluation.getName())), drafts.size() + " criteria");
        return drafts;
    }
}
