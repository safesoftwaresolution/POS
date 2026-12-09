package com.sciencebot.pos.cashregister;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Schema(description = "Consolidado de los turnos de caja del local en un período")
public record CashSummaryDto(
        LocalDateTime dateFrom,
        LocalDateTime dateTo,
        Map<String, BigDecimal> totalByPaymentMethod,
        @Schema(description = "Suma del efectivo esperado de todos los turnos, abiertos incluidos") BigDecimal expectedCash,
        @Schema(description = "Suma del efectivo contado de los turnos cerrados") BigDecimal countedCash,
        @Schema(description = "Suma de las diferencias de los turnos cerrados") BigDecimal netDifference,
        long openSessions,
        List<CashSessionDto> sessions
) {
}
