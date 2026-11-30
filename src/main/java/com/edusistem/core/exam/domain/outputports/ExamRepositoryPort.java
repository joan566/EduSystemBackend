package com.edusistem.core.exam.domain.outputports;

import com.edusistem.core.exam.domain.entity.Exam;
import com.edusistem.core.exam.domain.entity.ExamVersion;
import java.util.List;
import com.edusistem.core.exam.domain.vo.ExamView;
import com.edusistem.core.shared.domain.vo.PageQuery;
import com.edusistem.core.shared.domain.vo.PageResult;
import java.util.Optional;

public interface ExamRepositoryPort {

    /** Guarda el examen y, si {@code questions} no está vacío, reemplaza sus preguntas y opciones. */
    Exam save(Exam exam);

    /** Siempre con preguntas y opciones cargadas. */
    Optional<Exam> findById(Long id);

    Optional<ExamView> findViewById(Long id);

    PageResult<ExamView> findViewsByTeachingPeriodId(Long teachingPeriodId, PageQuery page);

    boolean hasSubmissions(Long examId);

    /** Cambia la respuesta correcta o la anulación de una pregunta sin recrearla (sus respuestas la referencian). */
    void updateQuestionKey(Long questionId, String correctOption, boolean voided);

    /** Versiones del examen ordenadas por código; vacía si el examen tiene una sola versión. */
    List<ExamVersion> findVersions(Long examId);

    /** Reemplaza las versiones del examen (lista vacía = una sola versión). */
    void replaceVersions(Long examId, List<ExamVersion> versions);

    void deleteById(Long id);
}
