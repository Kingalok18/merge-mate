package com.mergemate.service.rag;

import com.mergemate.service.code.IdentifierSplitter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Offline embeddings for tests and demos (app.rag.fake-embeddings=true).
 * Each word is hashed into one of 256 slots and counted, then the vector is normalised.
 * Texts sharing words get similar vectors - a rough stand-in for real "meaning" vectors.
 */
@Service
@ConditionalOnProperty(name = "app.rag.fake-embeddings", havingValue = "true", matchIfMissing = true)
public class FakeEmbeddingService implements EmbeddingService {

    static final int DIMENSIONS = 256;

    /** How many texts were embedded - lets tests check that unchanged chunks are not re-embedded. */
    private final AtomicInteger textsEmbedded = new AtomicInteger();

    @Override
    public List<float[]> embed(List<String> texts) {
        textsEmbedded.addAndGet(texts.size());
        return texts.stream().map(FakeEmbeddingService::vector).toList();
    }

    static float[] vector(String text) {
        float[] v = new float[DIMENSIONS];
        for (String word : IdentifierSplitter.expand(text).split("[^a-z0-9]+")) {
            if (word.length() < 2) continue;
            v[Math.floorMod(word.hashCode(), DIMENSIONS)] += 1f;
        }
        double norm = 0;
        for (float x : v) norm += x * x;
        norm = Math.sqrt(norm);
        if (norm > 0) {
            for (int i = 0; i < v.length; i++) v[i] /= (float) norm;
        }
        return v;
    }

    public int getTextsEmbedded() {
        return textsEmbedded.get();
    }
}
