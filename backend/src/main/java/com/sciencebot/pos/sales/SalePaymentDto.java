package com.sciencebot.pos.sales;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Schema(description = "Una parte del cobro de una venta con paymentMethod = MIXED")
public record SalePaymentDto(
        @Schema(description = "Código del método de pago de esta parte", example = "NEQUI")
        String paymentMethod,
        @Schema(description = "Valor cobrado por este medio", example = "8700.00")
        BigDecimal amount,
        @Schema(description = "Cuándo se cobró esta parte")
        LocalDateTime createdAt,
        @Schema(description = "Username de quien la cobró", example = "seller01")
        String recordedBy) {
}
