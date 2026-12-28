package com.sciencebot.pos.combos;

import java.math.BigDecimal;

/**
 * A component of a combo with what its product says today: name, list price and whether it can be sold.
 * {@code unitsPerPresentation} is 1 for the base unit, so one combo takes {@code quantity × unitsPerPresentation}
 * loose units of the product.
 */
public record ComboComponentDto(
        Long productId,
        String productName,
        Long presentationId,
        String presentationName,
        int quantity,
        int unitsPerPresentation,
        BigDecimal unitPrice,
        boolean active
) {
    /** Loose units of the product that ONE combo takes. */
    public int unitsPerCombo() {
        return quantity * unitsPerPresentation;
    }
}
