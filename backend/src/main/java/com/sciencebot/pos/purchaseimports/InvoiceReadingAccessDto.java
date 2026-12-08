package com.sciencebot.pos.purchaseimports;

import io.swagger.v3.oas.annotations.media.Schema;

public record InvoiceReadingAccessDto(
        @Schema(description = "Si la lectura de facturas está activada para este local")
        boolean enabled,
        @Schema(description = "Si el interruptor general del servidor está encendido; sin él ningún local puede usarla")
        boolean serverEnabled
) {}
