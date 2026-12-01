package com.sciencebot.pos.subscriptions;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The payment reference the SUPER_ADMIN confirmed outside the system. */
public record ApprovePlanRequestCommand(
        @NotBlank(message = "La referencia del pago es obligatoria")
        @Size(max = 200, message = "La referencia del pago admite hasta 200 caracteres")
        String paymentReference
) {}
