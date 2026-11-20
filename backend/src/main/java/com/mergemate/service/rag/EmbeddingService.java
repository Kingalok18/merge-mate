package com.mergemate.service.rag;

import java.util.List;

/**
 * Turns text into vectors ("embeddings") so similar meaning = similar vectors.
 * SpringAiEmbeddingService uses Gemini; FakeEmbeddingService works offline for tests.
 */
public interface EmbeddingService {

    /** One vector per text, in the same order. */
    List<float[]> embed(List<String> texts);

    default float[] embed(String text) {
        return embed(List.of(text)).getFirst();
    }
}
