package com.sciencebot.pos.purchaseimports;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.util.List;

@Schema(description = "Costo por unidad que tendría cada línea al confirmar. No guarda nada")
public record InvoiceCostsDto(
        @Schema(description = "Regla de la tienda con la que se calculó")
        boolean costIncludesTax,
        @Schema(description = "Una entrada por línea, en el mismo orden; null si todavía no se puede calcular")
        List<BigDecimal> unitCosts,
        @Schema(description = "Total con el que se registraría la compra; null mientras falte el costo de una línea que entra")
        BigDecimal total
) {}
