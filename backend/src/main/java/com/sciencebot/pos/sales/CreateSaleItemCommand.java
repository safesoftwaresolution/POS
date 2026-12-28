package com.sciencebot.pos.sales;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Ítem de una venta: un producto, un servicio o un combo (exactamente uno de los tres) y su cantidad")
public record CreateSaleItemCommand(
        @Schema(description = "ID del producto a vender (omitir si es un servicio o un combo)", example = "5", nullable = true)
        Long productId,
        @Schema(description = "ID del servicio a vender (omitir si es un producto o un combo)", example = "2", nullable = true)
        Long serviceId,
        @jakarta.validation.constraints.Positive
        @Schema(description = "Cantidad a vender", example = "2", requiredMode = Schema.RequiredMode.REQUIRED)
        int quantity,
        @Schema(description = "ID de la presentación (paquete...) en que se vende; omitir para vender la unidad suelta. "
                + "La cantidad se cuenta en esa presentación y el precio sale de ella", example = "3", nullable = true)
        Long presentationId,
        @Schema(description = "ID del combo a vender (omitir si es un producto o un servicio). La cantidad se cuenta en combos; "
                + "el precio y el IVA salen del combo", example = "4", nullable = true)
        Long comboId,
        @Schema(description = "Promoción de producto (precio fijo) con que se vende esta línea; omitir para el precio normal. "
                + "Debe estar vigente hoy y ligada a este producto y presentación: el servidor toma el precio de ella",
                example = "9", nullable = true)
        Long productPromotionId
) {
    /** Línea sin promoción de producto (forma anterior a ellas). */
    public CreateSaleItemCommand(Long productId, Long serviceId, int quantity, Long presentationId, Long comboId) {
        this(productId, serviceId, quantity, presentationId, comboId, null);
    }

    /** Línea de producto o servicio (forma anterior a los combos). */
    public CreateSaleItemCommand(Long productId, Long serviceId, int quantity, Long presentationId) {
        this(productId, serviceId, quantity, presentationId, null);
    }

    /** Línea sin presentación: unidad base (forma anterior a las presentaciones). */
    public CreateSaleItemCommand(Long productId, Long serviceId, int quantity) {
        this(productId, serviceId, quantity, null, null);
    }

    /** Línea de producto (forma original del comando). */
    public CreateSaleItemCommand(Long productId, int quantity) {
        this(productId, null, quantity, null, null);
    }
}
