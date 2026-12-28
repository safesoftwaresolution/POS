package com.sciencebot.pos.sales;

import jakarta.validation.Valid;
import java.util.List;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** {@code paymentMethod}, {@code customerId} and {@code items} (every line the sale should have) only apply to their own type. */
public record RequestSaleCorrectionCommand(
        @NotNull SaleCorrectionType type,
        @Size(max = 30) String paymentMethod,
        Long customerId,
        @NotBlank @Size(max = 500) String reason,
        @Size(max = 50) List<@Valid CreateSaleItemCommand> items) {

    public RequestSaleCorrectionCommand(SaleCorrectionType type, String paymentMethod, Long customerId, String reason) {
        this(type, paymentMethod, customerId, reason, null);
    }
}
