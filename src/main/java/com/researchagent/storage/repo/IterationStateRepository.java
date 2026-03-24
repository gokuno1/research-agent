package com.researchagent.storage.repo;

import com.researchagent.storage.entity.IterationStateEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IterationStateRepository extends JpaRepository<IterationStateEntity, Long> {
    List<IterationStateEntity> findByRunIdOrderByIterationIndexAsc(String runId);
}
