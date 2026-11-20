package com.shop.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProductCatalogTest {

    private final ProductCatalog catalog = new ProductCatalog();

    @Test
    void catalogHasAllProducts() {
        assertEquals(600, catalog.all().size());
    }

    @Test
    void findById() {
        assertTrue(catalog.findById("P-0001").isPresent());
    }
}
