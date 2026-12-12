package com.sciencebot.pos.promotions;

import java.util.List;

/** The store's promotion switch and its promotions, by name. */
public record PromotionCatalogDto(boolean enabled, List<PromotionDto> promotions) {
}
