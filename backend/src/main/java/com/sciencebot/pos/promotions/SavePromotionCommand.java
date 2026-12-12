package com.sciencebot.pos.promotions;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;

@Schema(description = "Datos para crear o editar una promoción de monto fijo")
public record SavePromotionCommand(
        @Schema(description = "Nombre de la promoción (máximo 60 caracteres, único en el local)", example = "Cliente frecuente",
                requiredMode = Schema.RequiredMode.REQUIRED)
        String name,
        @Schema(description = "Pesos que se descuentan del total del tiquete; mayor que cero, máximo dos decimales", example = "2000",
                requiredMode = Schema.RequiredMode.REQUIRED)
        BigDecimal amount
) {
}
