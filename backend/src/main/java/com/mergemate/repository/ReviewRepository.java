package com.mergemate.repository;

import com.mergemate.entity.Review;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ReviewRepository extends JpaRepository<Review, Long> {

    Optional<Review> findByRepoIdAndPrNumberAndCommitSha(Long repoId, int prNumber, String commitSha);

    long countByRepoIdAndPrNumber(Long repoId, int prNumber);

    List<Review> findByRepoId(Long repoId);
}
