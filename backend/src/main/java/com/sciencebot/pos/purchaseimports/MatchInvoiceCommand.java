package com.sciencebot.pos.purchaseimports;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "Datos del borrador para sugerir proveedor y productos")
public record MatchInvoiceCommand(
        @Schema(description = "Proveedor ya elegido; si es null se sugiere por NIT o nombre")
        Long supplierId,
        String supplierName,
        String supplierTaxId,
        String invoiceNumber,
        @Schema(description = "Descripciones de las líneas, en el orden del borrador")
        List<String> descriptions
) {}
