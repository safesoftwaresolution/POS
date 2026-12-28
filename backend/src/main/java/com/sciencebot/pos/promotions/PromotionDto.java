package com.sciencebot.pos.promotions;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * A promotion of the store: {@code amount} pesos off the whole ticket. With {@code minPurchase} it is a voucher, which
 * may also have a first day, a last day and days on which it is not received.
 */
public record PromotionDto(Long id, String name, BigDecimal amount, BigDecimal minPurchase, LocalDate validFrom,
                           LocalDate validUntil, List<LocalDate> blockedDates) {
    /** A plain promotion. */
    public PromotionDto(Long id, String name, BigDecimal amount) {
        this(id, name, amount, null, null, null, List.of());
    }
}
