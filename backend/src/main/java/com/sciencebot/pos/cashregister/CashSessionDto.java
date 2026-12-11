package com.sciencebot.pos.cashregister;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;

@Schema(description = "Turno de caja de un usuario: de la apertura con fondo inicial al cierre con el efectivo contado")
public record CashSessionDto(
        Long id,
        Long userId,
        @Schema(description = "Usuario dueño del turno", example = "ana") String username,
        CashSessionStatus status,
        @Schema(description = "Efectivo con el que se abrió la caja") BigDecimal openingFloat,
        LocalDateTime openedAt,
        LocalDateTime closedAt,
        @Schema(description = "Quien cerró el turno; distinto del dueño en un cierre forzado") String closedByUsername,
        @Schema(description = "Efectivo que debería haber: fondo + ventas en efectivo + abonos en efectivo - devoluciones en efectivo. En un turno abierto es el valor de este momento")
        BigDecimal expectedCash,
        @Schema(description = "Efectivo contado al cerrar") BigDecimal countedCash,
        @Schema(description = "Contado menos esperado; negativo es faltante") BigDecimal difference,
        String note,
        @Schema(description = "Turno abierto hace más tiempo del permitido: hay que cerrarlo") boolean stale,
        @Schema(description = "Total vendido por método de pago (fiado incluido, aunque no sea efectivo)")
        Map<String, BigDecimal> totalByPaymentMethod,
        @Schema(description = "Cantidad de ventas del turno") long salesCount,
        BigDecimal cashIn,
        BigDecimal cashOut
) {
}
