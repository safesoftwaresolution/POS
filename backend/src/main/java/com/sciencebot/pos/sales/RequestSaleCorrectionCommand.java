package com.sciencebot.pos.sales;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** {@code paymentMethod} and {@code customerId} only apply to their own type. */
public record RequestSaleCorrectionCommand(
        @NotNull SaleCorrectionType type,
        @Size(max = 30) String paymentMethod,
        Long customerId,
        @NotBlank @Size(max = 500) String reason) {
}
