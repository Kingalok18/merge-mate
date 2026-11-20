package com.mergemate.service.rag;

import com.mergemate.config.RagProperties;
import com.mergemate.entity.RagChunk;
import com.mergemate.repository.RagChunkRepository;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class HybridSearchServiceTest {

    private final KeywordSearchService keyword = mock(KeywordSearchService.class);
    private final VectorSearchService vector = mock(VectorSearchService.class);
    private final RagChunkRepository chunks = mock(RagChunkRepository.class);
    private final RagProperties props = new RagProperties(true, 60, 10, 20, 20, 60, 5, 0.5, 300, 100, 20);
    private final HybridSearchService hybrid = new HybridSearchService(keyword, vector, chunks, props);

    private static RagChunk chunk(long id) {
        RagChunk c = new RagChunk();
        c.setId(id);
        return c;
    }

    private void given(List<KeywordSearchService.Hit> k, List<VectorSearchService.Hit> v) {
        when(keyword.search(anyLong(), anyString(), anyInt(), any())).thenReturn(k);
        when(vector.search(anyLong(), anyString(), anyInt(), any())).thenReturn(v);
        when(chunks.findAllById(any())).thenAnswer(inv -> {
            List<RagChunk> list = new java.util.ArrayList<>();
            ((Iterable<Long>) inv.getArgument(0)).forEach(id -> list.add(chunk(id)));
            return list;
        });
    }

    @Test
    void chunkFoundByBothListsWinsWithReciprocalRankFusion() {
        // keyword: 1, 2, 3   vector: 3, 4, 1
        given(List.of(new KeywordSearchService.Hit(1, 9), new KeywordSearchService.Hit(2, 8), new KeywordSearchService.Hit(3, 7)),
              List.of(new VectorSearchService.Hit(3, 0.9), new VectorSearchService.Hit(4, 0.8), new VectorSearchService.Hit(1, 0.7)));

        var hits = hybrid.search(1L, "q", 5, null);

        // 1: 1/61 + 1/63 = 0.03227   3: 1/63 + 1/61 = 0.03227   2: 1/62   4: 1/62
        assertThat(hits).extracting(h -> h.chunk().getId()).containsExactlyInAnyOrder(1L, 3L, 2L, 4L);
        assertThat(hits.subList(0, 2)).extracting(h -> h.chunk().getId()).containsExactlyInAnyOrder(1L, 3L);
        assertThat(hits.get(0).foundBy()).isEqualTo("both");
        assertThat(hits.get(0).score()).isCloseTo(1.0 / 61 + 1.0 / 63, org.assertj.core.data.Offset.offset(1e-9));
        assertThat(hits).filteredOn(h -> h.chunk().getId() == 2L).singleElement()
                .satisfies(h -> assertThat(h.foundBy()).isEqualTo("keyword"));
        assertThat(hits).filteredOn(h -> h.chunk().getId() == 4L).singleElement()
                .satisfies(h -> assertThat(h.foundBy()).isEqualTo("meaning"));
    }

    @Test
    void onlyTopKAreReturned() {
        given(List.of(new KeywordSearchService.Hit(1, 9), new KeywordSearchService.Hit(2, 8), new KeywordSearchService.Hit(3, 7)),
              List.of());
        assertThat(hybrid.search(1L, "q", 2, null)).extracting(h -> h.chunk().getId()).containsExactly(1L, 2L);
    }

    @Test
    void notFoundWhenNoKeywordHitAndMeaningTooWeak() {
        given(List.of(), List.of(new VectorSearchService.Hit(7, 0.42)));
        assertThat(hybrid.search(1L, "capital of France", 5, null)).isEmpty();
    }

    @Test
    void strongMeaningMatchAloneIsEnough() {
        given(List.of(), List.of(new VectorSearchService.Hit(7, 0.81)));
        assertThat(hybrid.search(1L, "where do we take money", 5, null))
                .singleElement().satisfies(h -> assertThat(h.foundBy()).isEqualTo("meaning"));
    }

    @Test
    void cosineSimilarity() {
        assertThat(VectorSearchService.cosine(new float[]{1, 0}, new float[]{1, 0})).isCloseTo(1.0, org.assertj.core.data.Offset.offset(1e-6));
        assertThat(VectorSearchService.cosine(new float[]{1, 0}, new float[]{0, 1})).isCloseTo(0.0, org.assertj.core.data.Offset.offset(1e-6));
        assertThat(VectorSearchService.cosine(new float[]{1, 1}, new float[]{2, 2})).isCloseTo(1.0, org.assertj.core.data.Offset.offset(1e-6));
    }

    @Test
    void embeddingsSurviveTheBlobRoundTrip() {
        float[] v = {0.25f, -1.5f, 3.0f};
        assertThat(EmbeddingCodec.fromBytes(EmbeddingCodec.toBytes(v))).containsExactly(v);
    }
}
