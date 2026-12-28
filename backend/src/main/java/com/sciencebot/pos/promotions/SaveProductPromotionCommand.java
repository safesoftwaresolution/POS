package com.sciencebot.pos.promotions;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;

@Schema(description = "Datos para crear o editar una promoción de precio fijo de un producto o presentación")
public record SaveProductPromotionCommand(
        @Schema(description = "Nombre de la promoción (máximo 60 caracteres, único en el local)", example = "Preventa diciembre",
                requiredMode = Schema.RequiredMode.REQUIRED)
        String name,
        @Schema(description = "Producto al que queda ligada", example = "7", requiredMode = Schema.RequiredMode.REQUIRED)
        Long productId,
        @Schema(description = "Presentación a la que queda ligada; omitir para la unidad suelta del producto",
                example = "12", nullable = true)
        Long presentationId,
        @Schema(description = "Precio fijo promocional por unidad (o por presentación); mayor que cero, máximo dos decimales",
                example = "9000", requiredMode = Schema.RequiredMode.REQUIRED)
        BigDecimal promoPrice,
        @Schema(description = "Primer día de vigencia", example = "2026-12-20", requiredMode = Schema.RequiredMode.REQUIRED)
        LocalDate startsOn,
        @Schema(description = "Días que dura, contando el primero (1 a 366)", example = "12",
                requiredMode = Schema.RequiredMode.REQUIRED)
        Integer durationDays
) {
}
