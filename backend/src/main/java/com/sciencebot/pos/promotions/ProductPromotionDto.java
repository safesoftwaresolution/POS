package com.sciencebot.pos.promotions;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;

@Schema(description = "Promoción de precio fijo ligada a un producto o a una de sus presentaciones")
public record ProductPromotionDto(
        @Schema(description = "ID de la promoción", example = "3") Long id,
        @Schema(description = "Nombre de la promoción", example = "Preventa diciembre") String name,
        @Schema(description = "ID del producto", example = "7") Long productId,
        @Schema(description = "Nombre del producto", example = "Volador") String productName,
        @Schema(description = "ID de la presentación a la que queda ligada; null = la unidad suelta del producto",
                example = "12", nullable = true) Long presentationId,
        @Schema(description = "Nombre de la presentación; null si es la unidad suelta", example = "Caja x20",
                nullable = true) String presentationName,
        @Schema(description = "Precio fijo promocional: por unidad (o presentación), o del grupo si requiredQuantity es 2 o más",
                example = "9000.00") BigDecimal promoPrice,
        @Schema(description = "Primer día de vigencia", example = "2026-12-20") LocalDate startsOn,
        @Schema(description = "Último día de vigencia (incluido)", example = "2026-12-31") LocalDate endsOn,
        @Schema(description = "Días que dura la promoción, contando el primero y el último", example = "12")
        int durationDays,
        @Schema(description = "Vigente hoy: el POS solo la ofrece mientras lo está", example = "true") boolean validToday,
        @Schema(description = "Unidades iguales que forman el grupo; 1 = aplica desde una", example = "2") int requiredQuantity
) {
}
