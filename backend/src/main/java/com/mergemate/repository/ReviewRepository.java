package com.mergemate.repository;

import com.mergemate.entity.Review;
import com.mergemate.entity.RiskLevel;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface ReviewRepository extends JpaRepository<Review, Long> {

    Optional<Review> findByRepoIdAndPrNumberAndCommitSha(Long repoId, int prNumber, String commitSha);

    long countByRepoIdAndPrNumber(Long repoId, int prNumber);

    List<Review> findByRepoId(Long repoId);

    /** Review history of one user, optionally for one repo and/or one risk level, newest first. */
    @Query(value = """
            select r from Review r join fetch r.repo
            where r.repo.user.id = :userId
              and (:repoId is null or r.repo.id = :repoId)
              and (:risk is null or r.riskLevel = :risk)
            order by r.createdAt desc""",
           countQuery = """
            select count(r) from Review r
            where r.repo.user.id = :userId
              and (:repoId is null or r.repo.id = :repoId)
              and (:risk is null or r.riskLevel = :risk)""")
    Page<Review> search(Long userId, Long repoId, RiskLevel risk, Pageable pageable);

    @Query("select r from Review r join fetch r.repo where r.repo.user.id = :userId order by r.createdAt desc")
    List<Review> findAllForUser(Long userId);
}
