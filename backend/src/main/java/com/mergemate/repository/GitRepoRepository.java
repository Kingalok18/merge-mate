package com.mergemate.repository;

import com.mergemate.entity.GitRepo;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface GitRepoRepository extends JpaRepository<GitRepo, Long> {

    List<GitRepo> findByUserIdOrderByCreatedAtDesc(Long userId);

    boolean existsByUserIdAndFullName(Long userId, String fullName);

    /** Loads the repo together with its owner (needed outside a transaction, e.g. in @Async jobs). */
    @EntityGraph(attributePaths = "user")
    Optional<GitRepo> findWithUserById(Long id);
}
