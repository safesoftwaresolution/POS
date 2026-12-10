package com.sciencebot.pos.businesses;

import java.math.BigDecimal;
import java.util.List;

/** One page of the stock of every branch of a business. */
public record BranchInventoryDto(List<Item> items, int page, int size, long total) {

    /** A product of one branch; {@code quantityAvailable} is in loose units. */
    public record Item(Long storeId, String storeName, Long productId, String internalCode, String barcode, String name,
                       int quantityAvailable, int minStock, BigDecimal purchasePrice, BigDecimal salePrice) {}
}
