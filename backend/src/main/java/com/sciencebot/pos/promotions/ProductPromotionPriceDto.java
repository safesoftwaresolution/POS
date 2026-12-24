package com.sciencebot.pos.promotions;

import java.math.BigDecimal;

/** What a sale line takes from a product promotion that is valid today: its id, its name and its fixed price. */
public record ProductPromotionPriceDto(Long id, String name, BigDecimal price) {
}
