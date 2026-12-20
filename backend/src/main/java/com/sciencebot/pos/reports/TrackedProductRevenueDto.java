package com.sciencebot.pos.reports;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.util.List;

@Schema(description = "Cuánto generó en el período un producto que el administrador marcó para seguir")
public record TrackedProductRevenueDto(
        @Schema(description = "ID del producto", example = "1")
        Long productId,
        @Schema(description = "Nombre del producto", example = "Volador")
        String productName,
        @Schema(description = "Se vende por peso: quantitySold son gramos", example = "false")
        boolean soldByWeight,
        @Schema(description = "Unidades sueltas vendidas menos las devueltas (gramos si se vende por peso); un pack cuenta sus unidades",
                example = "7")
        long quantitySold,
        @Schema(description = "Ventas distintas en las que salió el producto", example = "2")
        long salesCount,
        @Schema(description = "Total vendido (con descuentos ya restados)", example = "7000.00")
        BigDecimal grossAmount,
        @Schema(description = "Total devuelto de esas ventas", example = "1000.00")
        BigDecimal returnedAmount,
        @Schema(description = "Total generado: vendido menos devuelto", example = "6000.00")
        BigDecimal netAmount,
        @Schema(description = "Lo generado repartido por método de pago, el de mayor valor primero; vacío si no hubo ventas")
        List<TrackedProductPaymentDto> payments,
        @Schema(description = "Cantidad vendida por presentación (neta de devoluciones); vacío si el producto no vendió "
                + "ninguna presentación (solo sueltos) o se vende por peso")
        List<TrackedProductPresentationDto> presentations
) {}
