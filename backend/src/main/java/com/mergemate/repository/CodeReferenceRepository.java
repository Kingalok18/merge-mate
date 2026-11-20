package com.mergemate.repository;

import com.mergemate.entity.CodeReference;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface CodeReferenceRepository extends JpaRepository<CodeReference, Long> {

    /** Everyone who calls a method with this name ("who calls calculateTotal?"). */
    List<CodeReference> findByRepoIdAndCalledMethod(Long repoId, String calledMethod);

    long countByRepoId(Long repoId);

    @Modifying
    @Query("delete from CodeReference r where r.repoId = :repoId")
    void deleteByRepoId(Long repoId);
}
