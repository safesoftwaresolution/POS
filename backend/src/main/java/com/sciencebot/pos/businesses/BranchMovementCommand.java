package com.sciencebot.pos.businesses;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** Stock entry or exit of a product of one branch, made by the owner of the business. */
public record BranchMovementCommand(
        @NotNull Long storeId,
        @NotNull Long productId,
        @NotNull @Pattern(regexp = "ENTRY|EXIT") String movementType,
        @Positive int quantity,
        @Size(max = 255) String reason) {}
