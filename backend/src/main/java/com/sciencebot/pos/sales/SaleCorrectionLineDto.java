package com.sciencebot.pos.sales;

import java.math.BigDecimal;

/** A line of a sale as a review request shows it: what it is, how many and at which price. */
public record SaleCorrectionLineDto(
        Long productId,
        Long presentationId,
        Long serviceId,
        Long comboId,
        Long productPromotionId,
        String name,
        int quantity,
        BigDecimal unitPrice,
        boolean soldByWeight) {
}
