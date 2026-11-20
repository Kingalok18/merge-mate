package com.mergemate.repository;

import com.mergemate.entity.BuildError;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BuildErrorRepository extends JpaRepository<BuildError, Long> {

    boolean existsByRunId(Long runId);
}
