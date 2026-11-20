package com.mergemate.service.rag;

import com.mergemate.config.RagProperties;
import com.mergemate.entity.ChunkType;
import com.mergemate.entity.RagChunk;
import com.mergemate.repository.RagChunkRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Hybrid search = keyword search (MySQL FULLTEXT) + meaning search (cosine on embeddings),
 * merged with Reciprocal Rank Fusion:  score(chunk) = sum over both lists of 1 / (k + rank).
 * A chunk near the top of both lists wins; a chunk found by only one list can still make it.
 */
@Service
@RequiredArgsConstructor
public class HybridSearchService {

    private final KeywordSearchService keywordSearch;
    private final VectorSearchService vectorSearch;
    private final RagChunkRepository chunkRepository;
    private final RagProperties props;

    public enum Mode { HYBRID, KEYWORD_ONLY, VECTOR_ONLY }

    public record Hit(RagChunk chunk, double score, Integer keywordRank, Integer vectorRank, Double cosine) {
        /** "both", "keyword" or "meaning" - shown on the source cards. */
        public String foundBy() {
            if (keywordRank != null && vectorRank != null) return "both";
            return keywordRank != null ? "keyword" : "meaning";
        }
    }

    public List<Hit> search(Long repoId, String query, int k, Set<ChunkType> types) {
        return search(repoId, query, k, types, Mode.HYBRID);
    }

    /** Mode lets the evaluation compare keyword-only, vector-only and hybrid. */
    public List<Hit> search(Long repoId, String query, int k, Set<ChunkType> types, Mode mode) {
        List<KeywordSearchService.Hit> keyword = mode == Mode.VECTOR_ONLY ? List.of()
                : keywordSearch.search(repoId, query, props.keywordTop(), types);
        List<VectorSearchService.Hit> vector = mode == Mode.KEYWORD_ONLY ? List.of()
                : vectorSearch.search(repoId, query, props.vectorTop(), types);

        // "Not found": no keyword match and nothing close enough in meaning
        double bestCosine = vector.isEmpty() ? 0 : vector.getFirst().cosine();
        if (keyword.isEmpty() && bestCosine < props.minScore()) {
            return List.of();
        }

        Map<Long, Double> score = new HashMap<>();
        Map<Long, Integer> keywordRank = new HashMap<>();
        Map<Long, Integer> vectorRank = new HashMap<>();
        Map<Long, Double> cosine = new HashMap<>();
        for (int i = 0; i < keyword.size(); i++) {
            long id = keyword.get(i).chunkId();
            keywordRank.put(id, i + 1);
            score.merge(id, 1.0 / (props.rrfK() + i + 1), Double::sum);
        }
        for (int i = 0; i < vector.size(); i++) {
            var hit = vector.get(i);
            // weak meaning matches don't count (they would add noise to good keyword results)
            if (hit.cosine() < props.minScore() && !keyword.isEmpty()) continue;
            vectorRank.put(hit.chunkId(), i + 1);
            cosine.put(hit.chunkId(), hit.cosine());
            score.merge(hit.chunkId(), 1.0 / (props.rrfK() + i + 1), Double::sum);
        }

        List<Long> top = score.entrySet().stream()
                .sorted(Map.Entry.<Long, Double>comparingByValue().reversed())
                .limit(k).map(Map.Entry::getKey).toList();
        Map<Long, RagChunk> chunks = chunkRepository.findAllById(top).stream()
                .collect(Collectors.toMap(RagChunk::getId, Function.identity()));

        List<Hit> hits = new ArrayList<>();
        for (Long id : top) {
            if (chunks.containsKey(id)) {
                hits.add(new Hit(chunks.get(id), score.get(id), keywordRank.get(id), vectorRank.get(id), cosine.get(id)));
            }
        }
        return hits;
    }
}
