package com.mergemate.repository;

import com.mergemate.entity.ChunkType;
import com.mergemate.entity.RagChunk;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface RagChunkRepository extends JpaRepository<RagChunk, Long> {

    List<RagChunk> findByRepoId(Long repoId);

    long countByRepoId(Long repoId);

    long countByRepoIdAndChunkType(Long repoId, ChunkType type);

    /** The METHOD chunk of `method` in `file` whose line range contains `line`. */
    @Query("""
            select c from RagChunk c
            where c.repoId = :repoId and c.chunkType = com.mergemate.entity.ChunkType.METHOD
              and c.filePath = :file and c.methodName = :method and c.startLine <= :line and c.endLine >= :line""")
    Optional<RagChunk> findMethodChunkAt(Long repoId, String file, String method, int line);

    @Modifying
    @Query("delete from RagChunk c where c.repoId = :repoId")
    void deleteByRepoId(Long repoId);
}
