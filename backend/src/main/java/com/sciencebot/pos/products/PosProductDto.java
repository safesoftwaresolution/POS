package com.sciencebot.pos.products;

import java.math.BigDecimal;

/**
 * Catalog line for the POS screen: only what the sales screen draws and searches, so the whole catalog travels
 * in one small response (no cost, tax, description or expiration).
 */
public record PosProductDto(
        Long id,
        String internalCode,
        String barcode,
        String name,
        String categoryName,
        BigDecimal salePrice,
        int quantityAvailable,
        int minStock,
        String imageUrl,
        java.util.List<PresentationDto> presentations
) {
}
