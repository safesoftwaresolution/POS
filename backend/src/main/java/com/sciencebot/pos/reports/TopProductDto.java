package com.sciencebot.pos.reports;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Producto en el ranking de más vendidos")
public record TopProductDto(
        @Schema(description = "ID del producto", example = "1")
        Long productId,
        @Schema(description = "Nombre del producto", example = "Arroz Diana 500g")
        String productName,
        @Schema(description = "Total vendido en el período: unidades, o gramos si el producto se vende por peso", example = "350")
        long quantitySold,
        @Schema(description = "Se vende por peso: quantitySold son gramos", example = "false")
        boolean soldByWeight
) {}
