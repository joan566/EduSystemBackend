package com.edusistem.core.exam.infrastructure.repository;

import com.edusistem.core.exam.infrastructure.entity.ExamVersionEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SpringDataExamVersionRepository extends JpaRepository<ExamVersionEntity, Long> {

    List<ExamVersionEntity> findByExamIdOrderByCodeAsc(Long examId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from ExamVersionEntity v where v.examId = :examId")
    void deleteByExamId(@Param("examId") Long examId);
}
