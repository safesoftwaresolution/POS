package com.sciencebot.pos.products;

import java.math.BigDecimal;

/** Data to create or edit a presentation. {@code barcode} and {@code unitMeasureCode} are optional. */
public record SavePresentationCommand(
        String name,
        int unitsPerPresentation,
        BigDecimal salePrice,
        String barcode,
        String unitMeasureCode
) {
}
