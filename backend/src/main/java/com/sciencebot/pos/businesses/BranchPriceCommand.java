package com.sciencebot.pos.businesses;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.math.BigDecimal;

/** New cost and sale price of a product of one branch, set by the owner of the business. */
public record BranchPriceCommand(
        @NotNull Long storeId,
        @NotNull Long productId,
        @NotNull @PositiveOrZero BigDecimal purchasePrice,
        @NotNull @PositiveOrZero BigDecimal salePrice) {}
