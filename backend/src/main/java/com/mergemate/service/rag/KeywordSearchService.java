package com.mergemate.service.rag;

import com.mergemate.entity.ChunkType;
import com.mergemate.service.code.IdentifierSplitter;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Keyword search with MySQL FULLTEXT (natural language mode).
 * Good at exact names like "calculateTotal". Note: by default MySQL ignores words shorter
 * than 3 characters and common stopwords ("the", "is", ...).
 */
@Service
@RequiredArgsConstructor
public class KeywordSearchService {

    private final JdbcTemplate jdbc;

    public record Hit(long chunkId, double score) {}

    public List<Hit> search(Long repoId, String query, int limit, Set<ChunkType> types) {
        String q = IdentifierSplitter.expand(query).replaceAll("[^a-z0-9 ]", " ").trim();
        if (q.isBlank()) return List.of();

        String typeFilter = types == null || types.isEmpty() ? ""
                : " AND chunk_type IN (" + types.stream().map(t -> "'" + t.name() + "'").collect(Collectors.joining(",")) + ")";
        String sql = "SELECT id, MATCH(search_text) AGAINST (? IN NATURAL LANGUAGE MODE) AS score "
                + "FROM rag_chunks WHERE repo_id = ? AND MATCH(search_text) AGAINST (? IN NATURAL LANGUAGE MODE)"
                + typeFilter + " ORDER BY score DESC LIMIT ?";

        List<Hit> hits = new ArrayList<>();
        jdbc.query(sql, rs -> {
            hits.add(new Hit(rs.getLong("id"), rs.getDouble("score")));
        }, q, repoId, q, limit);
        return hits;
    }
}
