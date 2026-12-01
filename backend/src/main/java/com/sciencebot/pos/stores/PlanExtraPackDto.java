package com.sciencebot.pos.stores;

import java.math.BigDecimal;

/** Extra document pack a plan offers: a number of electronic documents sold at a price in COP. Catalog only. */
public record PlanExtraPackDto(
    int documents,
    BigDecimal price
) {}
