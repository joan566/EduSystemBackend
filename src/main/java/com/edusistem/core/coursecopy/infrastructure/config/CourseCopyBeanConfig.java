package com.edusistem.core.coursecopy.infrastructure.config;

import com.edusistem.core.academic.domain.outputports.TeachingPeriodRepositoryPort;
import com.edusistem.core.activity.domain.inputports.ManageActivityUseCase;
import com.edusistem.core.audit.domain.inputports.RecordAuditUseCase;
import com.edusistem.core.coursecopy.application.use_case.service.TeachingPeriodCopyService;
import com.edusistem.core.evaluation.domain.outputports.EvaluationCategoryRepositoryPort;
import com.edusistem.core.evaluation.domain.outputports.EvaluationRepositoryPort;
import com.edusistem.core.exam.domain.inputports.ManageExamUseCase;
import com.edusistem.core.gradebook.domain.inputports.ManageRubricUseCase;
import com.edusistem.core.grading.domain.inputports.ConfigureGradingUseCase;
import com.edusistem.core.grading.domain.outputports.GradingConfigurationRepositoryPort;
import com.edusistem.core.shared.application.service.OwnershipGuard;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Registra como beans los casos de uso de la capa application del módulo coursecopy. */
@Configuration
public class CourseCopyBeanConfig {

    @Bean
    TeachingPeriodCopyService teachingPeriodCopyService(TeachingPeriodRepositoryPort teachingPeriods,
                                                        EvaluationRepositoryPort evaluations,
                                                        EvaluationCategoryRepositoryPort categories,
                                                        GradingConfigurationRepositoryPort configurations,
                                                        ConfigureGradingUseCase configureGrading,
                                                        ManageActivityUseCase activities, ManageRubricUseCase rubrics,
                                                        ManageExamUseCase exams, OwnershipGuard guard,
                                                        RecordAuditUseCase audit) {
        return new TeachingPeriodCopyService(teachingPeriods, evaluations, categories, configurations,
                configureGrading, activities, rubrics, exams, guard, audit);
    }
}
