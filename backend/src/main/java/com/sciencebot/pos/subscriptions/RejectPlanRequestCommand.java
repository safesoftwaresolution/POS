package com.sciencebot.pos.subscriptions;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Why the SUPER_ADMIN rejects a plan request; the store sees it in its notification. */
public record RejectPlanRequestCommand(
        @NotBlank(message = "El motivo es obligatorio")
        @Size(max = 500, message = "El motivo admite hasta 500 caracteres")
        String reason
) {}
