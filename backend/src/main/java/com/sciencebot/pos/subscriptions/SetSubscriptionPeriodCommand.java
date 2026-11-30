package com.sciencebot.pos.subscriptions;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * Manual period of a store. A date means paid until 23:59:59 of that day; null means courtesy with no expiry.
 */
public record SetSubscriptionPeriodCommand(
        LocalDate currentPeriodEnd,
        @NotBlank(message = "El motivo es obligatorio")
        @Size(max = 500, message = "El motivo admite hasta 500 caracteres")
        String reason
) {}
