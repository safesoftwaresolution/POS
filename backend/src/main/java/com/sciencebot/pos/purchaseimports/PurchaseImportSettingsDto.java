package com.sciencebot.pos.purchaseimports;

import io.swagger.v3.oas.annotations.media.Schema;

public record PurchaseImportSettingsDto(
        @Schema(description = "Si el costo de los productos guarda el IVA. Solo afecta compras nuevas")
        Boolean costIncludesTax
) {}
