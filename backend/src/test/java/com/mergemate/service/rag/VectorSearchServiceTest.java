package com.mergemate.service.rag;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class VectorSearchServiceTest {

    @Test
    void embeddingOutageGivesNoMeaningHitsInsteadOfAnError() {
        EmbeddingService broken = texts -> { throw new IllegalStateException("429 RESOURCE_EXHAUSTED"); };
        var service = new VectorSearchService(mock(JdbcTemplate.class), broken);

        assertThat(service.search(1L, "where is login handled", 20, null)).isEqualTo(List.of());
    }
}
