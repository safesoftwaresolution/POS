package com.sciencebot.pos.products;

import java.math.BigDecimal;

/** A way of selling a product (e.g. "Paquete x20"). The stock is always counted in base units. */
public record PresentationDto(
        Long id,
        Long productId,
        String name,
        int unitsPerPresentation,
        BigDecimal salePrice,
        String barcode,
        String unitMeasureCode,
        boolean active
) {
}
