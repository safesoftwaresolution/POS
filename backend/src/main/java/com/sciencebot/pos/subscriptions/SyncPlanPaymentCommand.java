package com.sciencebot.pos.subscriptions;

import jakarta.validation.constraints.NotBlank;

/** The payment provider's transaction id, as it comes back in {@code /plan?id=...}. Its format is checked by payments. */
public record SyncPlanPaymentCommand(@NotBlank(message = "El identificador de la transacción es obligatorio") String transactionId) {}
