package com.sciencebot.pos.subscriptions;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** What the ADMINISTRATOR of a store asks for: a plan and how often it is paid. */
public record CreatePlanRequestCommand(
        @NotBlank(message = "El plan es obligatorio")
        String planCode,
        @NotNull(message = "El período de pago es obligatorio")
        BillingCycle billingCycle
) {}
