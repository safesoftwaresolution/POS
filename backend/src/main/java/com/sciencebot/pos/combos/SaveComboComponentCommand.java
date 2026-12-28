package com.sciencebot.pos.combos;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Componente de un combo: un producto del local (su unidad o una de sus presentaciones) y cuántos lleva")
public record SaveComboComponentCommand(
        @Schema(description = "ID del producto", example = "5", requiredMode = Schema.RequiredMode.REQUIRED)
        Long productId,
        @Schema(description = "ID de la presentación del producto (paquete...); omitir para la unidad suelta", example = "3", nullable = true)
        Long presentationId,
        @Schema(description = "Cuántos de ese producto o presentación lleva el combo", example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
        int quantity
) {
}
