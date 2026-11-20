package com.mergemate.repository;

import com.mergemate.entity.BuildError;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface BuildErrorRepository extends JpaRepository<BuildError, Long> {

    boolean existsByRunId(Long runId);

    List<BuildError> findByRepoId(Long repoId);

    @Query("select e from BuildError e join fetch e.repo where e.repo.user.id = :userId order by e.createdAt desc")
    List<BuildError> findAllForUser(Long userId);
}
