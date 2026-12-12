package com.sciencebot.pos.promotions;

import java.math.BigDecimal;

/** A promotion of the store: {@code amount} pesos off the whole ticket. */
public record PromotionDto(Long id, String name, BigDecimal amount) {
}
