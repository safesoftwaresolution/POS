package com.sciencebot.pos.sales;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;

@Schema(description = "Ítem de una venta con totales calculados")
public record SaleItemDto(
        @Schema(description = "Identificador del ítem", example = "1")
        Long id,
        @Schema(description = "ID del producto vendido (null si la línea es un servicio)", example = "1", nullable = true)
        Long productId,
        @Schema(description = "Nombre del producto o servicio vendido", example = "Arroz Diana 500g")
        String productName,
        @Schema(description = "Cantidad vendida", example = "3")
        int quantity,
        @Schema(description = "Precio unitario al momento de la venta", example = "3200.00")
        BigDecimal unitPrice,
        @Schema(description = "Subtotal del ítem (unitPrice × quantity)", example = "9600.00")
        BigDecimal subtotal,
        @Schema(description = "Tasa de impuesto / IVA aplicada", example = "19.00")
        BigDecimal taxRate,
        @Schema(description = "Monto de impuesto / IVA calculado", example = "1532.77")
        BigDecimal taxAmount,
        @Schema(description = "Tipo de línea: PRODUCT o SERVICE", example = "PRODUCT")
        SaleItemType itemType,
        @Schema(description = "ID del servicio vendido (null si la línea es un producto)", example = "2", nullable = true)
        Long serviceId,
        @Schema(description = "Código de unidad de medida DIAN con que se facturó (null en ventas anteriores a los servicios)", example = "94", nullable = true)
        String unitMeasureCode,
        @Schema(description = "Código UNSPSC con que se facturó (null en ventas anteriores a los servicios)", example = "90111500", nullable = true)
        String unspscCode,
        @Schema(description = "ID de la presentación vendida (null = unidad suelta)", example = "3", nullable = true)
        Long presentationId,
        @Schema(description = "Unidades sueltas que descontó la línea (cantidad × unidades por presentación); en un combo, los combos vendidos", example = "40")
        int units,
        @Schema(description = "ID del combo vendido (null si la línea no es un combo)", example = "4", nullable = true)
        Long comboId,
        @Schema(description = "Se vendió por peso: quantity y units son gramos y unitPrice es el precio por kilo", example = "false")
        boolean soldByWeight,
        @Schema(description = "Promoción de producto con que se vendió la línea (null = precio normal)", example = "9", nullable = true)
        Long productPromotionId,
        @Schema(description = "Nombre de la promoción con que se vendió la línea", example = "Preventa diciembre", nullable = true)
        String promotionName,
        @Schema(description = "Precio normal que reemplazó la promoción (unitPrice es el precio promocional)", example = "10000.00", nullable = true)
        BigDecimal regularUnitPrice
) {
    /** Línea sin promoción de producto (forma anterior a ellas). */
    public SaleItemDto(Long id, Long productId, String productName, int quantity, BigDecimal unitPrice,
                       BigDecimal subtotal, BigDecimal taxRate, BigDecimal taxAmount, SaleItemType itemType,
                       Long serviceId, String unitMeasureCode, String unspscCode, Long presentationId, int units,
                       Long comboId, boolean soldByWeight) {
        this(id, productId, productName, quantity, unitPrice, subtotal, taxRate, taxAmount, itemType, serviceId,
                unitMeasureCode, unspscCode, presentationId, units, comboId, soldByWeight, null, null, null);
    }

    /** Línea anterior a la venta por peso. */
    public SaleItemDto(Long id, Long productId, String productName, int quantity, BigDecimal unitPrice,
                       BigDecimal subtotal, BigDecimal taxRate, BigDecimal taxAmount, SaleItemType itemType,
                       Long serviceId, String unitMeasureCode, String unspscCode, Long presentationId, int units,
                       Long comboId) {
        this(id, productId, productName, quantity, unitPrice, subtotal, taxRate, taxAmount, itemType, serviceId,
                unitMeasureCode, unspscCode, presentationId, units, comboId, false);
    }

    /** Línea de producto o servicio (forma anterior a los combos). */
    public SaleItemDto(Long id, Long productId, String productName, int quantity, BigDecimal unitPrice,
                       BigDecimal subtotal, BigDecimal taxRate, BigDecimal taxAmount, SaleItemType itemType,
                       Long serviceId, String unitMeasureCode, String unspscCode, Long presentationId, int units) {
        this(id, productId, productName, quantity, unitPrice, subtotal, taxRate, taxAmount, itemType, serviceId,
                unitMeasureCode, unspscCode, presentationId, units, null);
    }

    public SaleItemDto(Long id, Long productId, String productName, int quantity, BigDecimal unitPrice,
                       BigDecimal subtotal, BigDecimal taxRate, BigDecimal taxAmount, SaleItemType itemType,
                       Long serviceId, String unitMeasureCode, String unspscCode) {
        this(id, productId, productName, quantity, unitPrice, subtotal, taxRate, taxAmount, itemType, serviceId,
                unitMeasureCode, unspscCode, null, quantity);
    }

    public SaleItemDto(Long id, Long productId, String productName, int quantity, BigDecimal unitPrice,
                       BigDecimal subtotal, BigDecimal taxRate, BigDecimal taxAmount) {
        this(id, productId, productName, quantity, unitPrice, subtotal, taxRate, taxAmount,
                SaleItemType.PRODUCT, null, null, null);
    }

    public SaleItemDto(Long id, Long productId, String productName, int quantity, BigDecimal unitPrice, BigDecimal subtotal) {
        this(id, productId, productName, quantity, unitPrice, subtotal, BigDecimal.ZERO, BigDecimal.ZERO);
    }
}
