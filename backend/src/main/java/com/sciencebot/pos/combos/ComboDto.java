package com.sciencebot.pos.combos;

import java.math.BigDecimal;
import java.util.List;

/**
 * A combo of the store. {@code regularPrice} is what its components cost bought one by one today (reference only);
 * {@code sellable} is false when the combo or any of its products or presentations is inactive.
 */
public record ComboDto(
        Long id,
        String name,
        BigDecimal salePrice,
        BigDecimal taxRate,
        boolean active,
        List<ComboComponentDto> components,
        BigDecimal regularPrice,
        boolean sellable
) {
}
