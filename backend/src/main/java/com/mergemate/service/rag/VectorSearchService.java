package com.mergemate.service.rag;

import com.mergemate.entity.ChunkType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * "Meaning" search: cosine similarity between the question's vector and every chunk's vector.
 * A repo's vectors are loaded from MySQL once and kept in memory (cleared after re-indexing).
 * For a few thousand chunks this brute-force loop takes a few milliseconds - no vector database needed.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VectorSearchService {

    private final JdbcTemplate jdbc;
    private final EmbeddingService embeddingService;
    private final Map<Long, List<Entry>> cache = new ConcurrentHashMap<>();
    /** Same question asked again (or searched in another mode) -> no new embedding API call. */
    private final Map<String, float[]> queryVectors = new ConcurrentHashMap<>();

    record Entry(long chunkId, ChunkType type, float[] vector) {}

    public record Hit(long chunkId, double cosine) {}

    public List<Hit> search(Long repoId, String query, int limit, Set<ChunkType> types) {
        float[] q;
        try {
            q = queryVectors.computeIfAbsent(query, embeddingService::embed);
        } catch (RuntimeException e) {
            // e.g. the free embedding quota is used up: hybrid search carries on with keywords only
            log.warn("Meaning search unavailable ({}), using keyword search only",
                    String.valueOf(e.getMessage()).lines().findFirst().orElse(""));
            return List.of();
        }
        if (queryVectors.size() > 500) queryVectors.clear();   // keep the cache small
        List<Hit> hits = new ArrayList<>();
        for (Entry e : vectors(repoId)) {
            if (types != null && !types.isEmpty() && !types.contains(e.type())) continue;
            if (e.vector().length != q.length) continue;   // e.g. indexed with another embedding model
            hits.add(new Hit(e.chunkId(), cosine(q, e.vector())));
        }
        hits.sort(Comparator.comparingDouble(Hit::cosine).reversed());
        return hits.subList(0, Math.min(limit, hits.size()));
    }

    public void clearCache(Long repoId) {
        cache.remove(repoId);
    }

    private List<Entry> vectors(Long repoId) {
        return cache.computeIfAbsent(repoId, id -> jdbc.query(
                "SELECT id, chunk_type, embedding FROM rag_chunks WHERE repo_id = ? AND embedding IS NOT NULL",
                (rs, n) -> new Entry(rs.getLong("id"), ChunkType.valueOf(rs.getString("chunk_type")),
                        EmbeddingCodec.fromBytes(rs.getBytes("embedding"))),
                id));
    }

    /** cos(a, b) = a·b / (|a| |b|): 1 = same direction (same meaning), 0 = unrelated. */
    static double cosine(float[] a, float[] b) {
        double dot = 0, na = 0, nb = 0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            na += a[i] * a[i];
            nb += b[i] * b[i];
        }
        return dot / (Math.sqrt(na) * Math.sqrt(nb) + 1e-10);
    }
}
