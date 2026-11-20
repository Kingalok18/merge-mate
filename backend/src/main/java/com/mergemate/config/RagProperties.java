package com.mergemate.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Knowledge base and hybrid search settings ("app.rag.*"). */
@ConfigurationProperties(prefix = "app.rag")
public record RagProperties(
        boolean fakeEmbeddings,
        int textChunkLines,
        int textChunkOverlap,
        int keywordTop,
        int vectorTop,
        int rrfK,
        int topK,
        double minScore,
        int maxFiles,
        int maxFileKb,
        int embeddingBatch) {}
