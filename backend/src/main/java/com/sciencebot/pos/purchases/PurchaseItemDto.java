package com.sciencebot.pos.purchases;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;

@Schema(description = "Ítem de una orden de compra con totales")
public record PurchaseItemDto(
        @Schema(description = "Identificador del ítem", example = "1")
        Long id,
        @Schema(description = "ID del producto", example = "5")
        Long productId,
        @Schema(description = "Nombre del producto", example = "Arroz Diana 500g")
        String productName,
        @Schema(description = "Cantidad comprada", example = "100")
        int quantity,
        @Schema(description = "Costo unitario en esta compra", example = "2500.00")
        BigDecimal unitCost,
        @Schema(description = "Subtotal (unitCost × quantity)", example = "250000.00")
        BigDecimal subtotal,
        @Schema(description = "Presentación comprada, o null si se compró por unidad", example = "7", nullable = true)
        Long presentationId,
        @Schema(description = "Nombre de la presentación comprada", example = "Paquete x20", nullable = true)
        String presentationName,
        @Schema(description = "Unidades sueltas que entraron al stock (quantity × unidades de la presentación)", example = "60")
        int units,
        @Schema(description = "Se compró por peso: quantity y units son gramos y unitCost es el costo por kilo", example = "false")
        boolean soldByWeight
) {
    public PurchaseItemDto(Long id, Long productId, String productName, int quantity, BigDecimal unitCost, BigDecimal subtotal,
                           Long presentationId, String presentationName, int units) {
        this(id, productId, productName, quantity, unitCost, subtotal, presentationId, presentationName, units, false);
    }

    public PurchaseItemDto(Long id, Long productId, String productName, int quantity, BigDecimal unitCost, BigDecimal subtotal) {
        this(id, productId, productName, quantity, unitCost, subtotal, null, null, quantity);
    }
}
