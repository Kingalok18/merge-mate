package com.shop.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

/**
 * Searches orders with plain SQL (for the admin screen).
 */
@Repository
public class OrderSearchRepository {

    private final JdbcTemplate jdbcTemplate;

    public OrderSearchRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<Map<String, Object>> findByStatus(String status) {
        String sql = "SELECT * FROM orders WHERE status = '" + status + "'";
        return jdbcTemplate.queryForList(sql);
    }
}
