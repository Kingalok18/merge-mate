package com.mergemate.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * One piece of the knowledge base: a method, a class summary, ~60 lines of another file,
 * a saved review or a build error. search_text has a MySQL FULLTEXT index (keyword search);
 * embedding holds the vector (meaning search).
 */
@Entity
@Table(name = "rag_chunks", indexes = @Index(name = "idx_rag_repo", columnList = "repo_id"))
@Getter
@Setter
@NoArgsConstructor
public class RagChunk {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "repo_id", nullable = false)
    private Long repoId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ChunkType chunkType;

    @Column(length = 500)
    private String filePath;

    @Column(length = 200)
    private String className;

    @Column(length = 200)
    private String methodName;

    @Column(length = 500)
    private String signature;

    private Integer startLine;
    private Integer endLine;

    /** Review id or build error id for REVIEW / BUILD_ERROR chunks. */
    @Column(length = 100)
    private String sourceRef;

    @Column(nullable = false, columnDefinition = "MEDIUMTEXT")
    private String content;

    /** content + split identifiers, lowercase. FULLTEXT-indexed (see FulltextIndexInitializer). */
    @Column(nullable = false, columnDefinition = "MEDIUMTEXT")
    private String searchText;

    /** SHA-256 of content: unchanged content keeps its old embedding (no new API call). */
    @Column(nullable = false, length = 64)
    private String contentHash;

    /** float[] stored as bytes (see EmbeddingCodec). */
    @Column(columnDefinition = "MEDIUMBLOB")
    private byte[] embedding;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        createdAt = LocalDateTime.now();
    }
}
