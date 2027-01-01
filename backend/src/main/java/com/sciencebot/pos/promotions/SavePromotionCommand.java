package com.sciencebot.pos.promotions;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Schema(description = "Datos para crear o editar una promoción de monto fijo")
public record SavePromotionCommand(
        @Schema(description = "Nombre de la promoción (máximo 60 caracteres, único en el local)", example = "Cliente frecuente",
                requiredMode = Schema.RequiredMode.REQUIRED)
        String name,
        @Schema(description = "Pesos que se descuentan del total del tiquete; mayor que cero, máximo dos decimales", example = "2000",
                requiredMode = Schema.RequiredMode.REQUIRED)
        BigDecimal amount,
        @Schema(description = "Compra mínima: con ella la promoción es un bono (mayor que su valor)", example = "50000")
        BigDecimal minPurchase,
        @Schema(description = "Solo bonos: primer día en que se recibe", example = "2026-12-24")
        LocalDate validFrom,
        @Schema(description = "Solo bonos: último día en que se recibe", example = "2027-01-15")
        LocalDate validUntil,
        @Schema(description = "Solo bonos: días en que no se recibe", example = "[\"2026-12-24\"]")
        List<LocalDate> blockedDates
) {
    /** A plain promotion. */
    public SavePromotionCommand(String name, BigDecimal amount) {
        this(name, amount, null, null, null, null);
    }
}
