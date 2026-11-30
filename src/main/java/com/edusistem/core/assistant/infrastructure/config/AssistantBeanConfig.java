package com.edusistem.core.assistant.infrastructure.config;

import com.edusistem.core.academic.domain.inputports.QueryTeacherScheduleUseCase;
import com.edusistem.core.academic.domain.outputports.TeachingPeriodRepositoryPort;
import com.edusistem.core.assistant.application.use_case.service.AtRiskService;
import com.edusistem.core.assistant.application.use_case.service.PendingWorkService;
import com.edusistem.core.assistant.domain.outputports.PendingWorkQueryPort;
import com.edusistem.core.evaluation.domain.outputports.EvaluationCategoryRepositoryPort;
import com.edusistem.core.evaluation.domain.outputports.EvaluationRepositoryPort;
import com.edusistem.core.grading.domain.outputports.EvaluationResultsPort;
import com.edusistem.core.grading.domain.outputports.GradingConfigurationRepositoryPort;
import com.edusistem.core.grading.domain.outputports.GradingScaleRepositoryPort;
import com.edusistem.core.shared.application.service.OwnershipGuard;
import com.edusistem.core.student.domain.outputports.StudentRepositoryPort;
import java.time.Clock;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Registra como beans los casos de uso de la capa application del módulo assistant. */
@Configuration
public class AssistantBeanConfig {

    @Bean
    PendingWorkService pendingWorkService(PendingWorkQueryPort query, QueryTeacherScheduleUseCase schedule) {
        return new PendingWorkService(query, schedule);
    }

    @Bean
    AtRiskService atRiskService(TeachingPeriodRepositoryPort teachingPeriods,
                                GradingConfigurationRepositoryPort configurations, GradingScaleRepositoryPort scales,
                                EvaluationResultsPort results, EvaluationRepositoryPort evaluations,
                                EvaluationCategoryRepositoryPort categories, StudentRepositoryPort students,
                                OwnershipGuard guard, Clock clock, ZoneId schoolZoneId) {
        return new AtRiskService(teachingPeriods, configurations, scales, results, evaluations, categories, students,
                guard, clock, schoolZoneId);
    }
}
