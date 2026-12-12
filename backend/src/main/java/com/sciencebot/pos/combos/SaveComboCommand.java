package com.sciencebot.pos.combos;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.util.List;

@Schema(description = "Datos para crear o editar un combo")
public record SaveComboCommand(
        @Schema(description = "Nombre del combo (máximo 100 caracteres)", example = "Combo Desayuno", requiredMode = Schema.RequiredMode.REQUIRED)
        String name,
        @Schema(description = "Precio de venta del combo, con IVA incluido; mayor que cero", example = "10000", requiredMode = Schema.RequiredMode.REQUIRED)
        BigDecimal salePrice,
        @Schema(description = "IVA del combo: 0, 5 o 19. Si se omite, toma el más alto de sus productos", example = "19", nullable = true)
        BigDecimal taxRate,
        @Schema(description = "Componentes del combo (al menos uno)", requiredMode = Schema.RequiredMode.REQUIRED)
        List<SaveComboComponentCommand> components
) {
}
