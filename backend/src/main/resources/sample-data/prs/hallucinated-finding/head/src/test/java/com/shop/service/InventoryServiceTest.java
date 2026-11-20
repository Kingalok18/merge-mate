package com.shop.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class InventoryServiceTest {

    private final InventoryService inventoryService = new InventoryService();

    @Test
    void lowStockListsOnlyProductsBelowThreshold() {
        assertEquals(List.of("BAG-3"), inventoryService.lowStockProducts(10));
    }
}
