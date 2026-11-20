package com.mergemate.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Hibernate creates the tables but can't create a MySQL FULLTEXT index,
 * so we add it once at startup if it isn't there yet.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FulltextIndexInitializer implements ApplicationRunner {

    private final JdbcTemplate jdbc;

    @Override
    public void run(ApplicationArguments args) {
        Integer exists = jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.statistics
                WHERE table_schema = DATABASE() AND table_name = 'rag_chunks' AND index_name = 'ft_search_text'
                """, Integer.class);
        if (exists == null || exists == 0) {
            jdbc.execute("CREATE FULLTEXT INDEX ft_search_text ON rag_chunks(search_text)");
            log.info("Created FULLTEXT index ft_search_text on rag_chunks");
        }
    }
}
