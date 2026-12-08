package com.sciencebot.pos.purchaseimports;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Schema(description = "Borrador leído de las fotos de una factura. No está guardado y debe revisarse")
public record InvoiceDraftDto(
        String supplierName,
        String supplierTaxId,
        String invoiceNumber,
        LocalDate issueDate,
        BigDecimal subtotal,
        BigDecimal tax,
        BigDecimal discount,
        BigDecimal total,
        @Schema(description = "Si los precios de las líneas ya incluyen IVA; null si la factura no lo deja claro")
        Boolean pricesIncludeTax,
        List<Line> lines,
        List<Alert> alerts,
        @Schema(description = "Huella SHA-256 de cada foto analizada, en el orden en que se enviaron")
        List<String> photoHashes,
        @Schema(description = "Firma de esta lectura; se devuelve al confirmar")
        String readingToken
) {
    public record Line(
            String description,
            BigDecimal quantity,
            String unit,
            BigDecimal unitPrice,
            BigDecimal lineTotal,
            BigDecimal taxRate,
            BigDecimal discount,
            @Schema(description = "False si la cantidad falta o tiene decimales: debe corregirse o excluirse")
            boolean wholeQuantity
    ) {}

    public InvoiceDraftDto withReadingToken(String token) {
        return new InvoiceDraftDto(supplierName, supplierTaxId, invoiceNumber, issueDate, subtotal, tax, discount,
                total, pricesIncludeTax, lines, alerts, photoHashes, token);
    }

    /** @param line zero-based index in {@code lines}, or null when the alert is about the whole document */
    public record Alert(String field, Integer line, String message) {}
}
