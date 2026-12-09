package com.sciencebot.pos.purchases;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;

@Schema(description = "Ítem de una compra")
public record CreatePurchaseItemCommand(
        @Schema(description = "ID del producto comprado", example = "5", requiredMode = Schema.RequiredMode.REQUIRED)
        Long productId,
        @Schema(description = "Cantidad comprada (unidades, o presentaciones si se envía presentationId)", example = "100", requiredMode = Schema.RequiredMode.REQUIRED)
        int quantity,
        @Schema(description = "Costo de una unidad (o de una presentación si se envía presentationId) en esta compra", example = "2500.00", requiredMode = Schema.RequiredMode.REQUIRED)
        BigDecimal unitCost,
        @Schema(description = "Vencimiento de la mercancía que llega (opcional). Si se envía, la compra guarda un lote con estas unidades",
                example = "2027-01-15", nullable = true)
        LocalDate expirationDate,
        @Schema(description = "Código de lote del proveedor (opcional, solo con expirationDate)", example = "L-2210", nullable = true)
        String lotCode,
        @Schema(description = "Presentación comprada (opcional, p. ej. \"Paquete x20\"). Con ella, quantity son presentaciones y "
                + "unitCost el costo de UNA presentación; entran quantity × unidades de la presentación al stock", nullable = true)
        Long presentationId
) {
    public CreatePurchaseItemCommand(Long productId, int quantity, BigDecimal unitCost) {
        this(productId, quantity, unitCost, null, null, null);
    }

    public CreatePurchaseItemCommand(Long productId, int quantity, BigDecimal unitCost, LocalDate expirationDate, String lotCode) {
        this(productId, quantity, unitCost, expirationDate, lotCode, null);
    }
}
