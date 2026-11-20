package com.mergemate.repository;

import com.mergemate.entity.GitRepo;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface GitRepoRepository extends JpaRepository<GitRepo, Long> {

    List<GitRepo> findByUserIdOrderByCreatedAtDesc(Long userId);

    boolean existsByUserIdAndFullName(Long userId, String fullName);
}
