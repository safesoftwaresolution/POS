package com.sciencebot.pos.purchaseimports;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Schema(description = "Factura revisada. Se registra completa o no se registra")
public record ConfirmInvoiceCommand(
        @Schema(description = "El readingToken que devolvió la lectura de estas mismas fotos")
        String readingToken,
        Long supplierId,
        String invoiceNumber,
        @Schema(description = "La regla de costo que se mostró al revisar")
        Boolean costIncludesTax,
        @Schema(description = "Si los valores de las líneas y el descuento general incluyen IVA")
        Boolean amountsIncludeTax,
        @Schema(description = "Descuento de toda la factura, todavía no restado de las líneas; se reparte entre ellas")
        BigDecimal invoiceDiscount,
        List<Item> items,
        @Schema(description = "Proveedor que se crea con esta compra; se envía en lugar de supplierId")
        NewSupplier newSupplier
) {
    /** A supplier that does not exist yet. It is only saved if the whole confirmation is. */
    public record NewSupplier(String companyName, String taxId) {}

    /**
     * Quantities are decimals on purpose: a fraction must be rejected, not truncated while parsing.
     *
     * @param excluded  not received into stock; it still takes its share of the invoice discount
     * @param amount    value of the whole line before {@code discount}
     * @param discount  discount of this line, not already subtracted from {@code amount}
     * @param newSalePrice new sale price of an existing product, typed in the review; null keeps the current one
     */
    public record Item(
            String description,
            boolean excluded,
            Long productId,
            NewProduct newProduct,
            BigDecimal quantity,
            BigDecimal unitsPerPackage,
            BigDecimal amount,
            BigDecimal discount,
            BigDecimal taxRate,
            LocalDate expirationDate,
            String lotCode,
            BigDecimal newSalePrice
    ) {}

    /** A product created by this confirmation. Its stock comes only from the purchase. */
    public record NewProduct(
            String internalCode,
            String barcode,
            String name,
            Long categoryId,
            Long subcategoryId,
            BigDecimal salePrice
    ) {}
}
