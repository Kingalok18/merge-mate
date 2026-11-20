package com.mergemate.service.rag;

import com.mergemate.config.RagProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Real embeddings from Gemini through Spring AI's EmbeddingModel.
 * Sends small batches and waits + retries when the free tier's rate limit is hit.
 */
@Slf4j
@Service
@ConditionalOnProperty(name = "app.rag.fake-embeddings", havingValue = "false")
public class SpringAiEmbeddingService implements EmbeddingService {

    private static final int MAX_TRIES = 5;

    private final EmbeddingModel embeddingModel;
    private final int batchSize;

    public SpringAiEmbeddingService(EmbeddingModel embeddingModel, RagProperties props) {
        this.embeddingModel = embeddingModel;
        this.batchSize = props.embeddingBatch();
    }

    @Override
    public List<float[]> embed(List<String> texts) {
        List<float[]> vectors = new ArrayList<>(texts.size());
        for (int from = 0; from < texts.size(); from += batchSize) {
            List<String> batch = texts.subList(from, Math.min(from + batchSize, texts.size()));
            vectors.addAll(embedWithRetry(batch));
        }
        return vectors;
    }

    private List<float[]> embedWithRetry(List<String> batch) {
        long waitMs = 2_000;
        for (int attempt = 1; ; attempt++) {
            try {
                return embeddingModel.embed(batch);
            } catch (RuntimeException e) {
                if (attempt >= MAX_TRIES) throw e;
                log.warn("Embedding batch failed (attempt {}): {} - waiting {} ms", attempt, e.getMessage(), waitMs);
                sleep(waitMs);
                waitMs *= 2;   // 2s, 4s, 8s, 16s
            }
        }
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
