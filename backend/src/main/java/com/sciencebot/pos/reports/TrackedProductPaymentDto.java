package com.sciencebot.pos.reports;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;

@Schema(description = "Parte de lo generado por un producto seguido que entró con un método de pago")
public record TrackedProductPaymentDto(
        @Schema(description = "Código del método de pago (CASH, NEQUI, TRANSFER, CARD, CREDIT...)", example = "NEQUI")
        String method,
        @Schema(description = "Ventas distintas del producto pagadas (en todo o en parte) con este método", example = "5")
        long salesCount,
        @Schema(description = "Generado con este método, neto de devoluciones. En una venta mixta la línea se reparte "
                + "en proporción a lo que pagó cada método", example = "1500.00")
        BigDecimal amount
) {}
