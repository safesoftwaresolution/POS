package com.sciencebot.pos.cashregister;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Schema(description = "What the closing receipt of a cash session prints: the float, the cash that came in, the other "
        + "payment methods with how many payments each, the money taken out and the cash to hand over")
public record CashClosingReportDto(
        Long sessionId,
        @Schema(description = "Cashier who owns the session", example = "ana") String username,
        @Schema(description = "Who closed it; differs from the cashier on a forced close") String closedByUsername,
        CashSessionStatus status,
        LocalDateTime openedAt,
        LocalDateTime closedAt,
        @Schema(description = "Cash the drawer was opened with (the float)") BigDecimal openingFloat,
        @Schema(description = "Cash part of the session's sales") BigDecimal cashSales,
        @Schema(description = "Credit payments received in cash") BigDecimal cashCreditPayments,
        @Schema(description = "Cash given back on returns") BigDecimal cashRefunds,
        @Schema(description = "Money put into the drawer outside of sales") BigDecimal cashIn,
        @Schema(description = "Money taken out of the drawer (expenses)") BigDecimal cashOut,
        @Schema(description = "Cash to hand over: float + cash received + money put in - money taken out") BigDecimal expectedCash,
        BigDecimal countedCash,
        @Schema(description = "Counted minus expected; negative is a shortage") BigDecimal difference,
        String note,
        long salesCount,
        @Schema(description = "Sold on credit during the session (informative, it is not cash)") BigDecimal creditSales,
        @Schema(description = "Sales paid with methods other than cash and credit (Nequi, transfer, card...), largest first")
        List<PaymentMethodLine> nonCashPayments,
        @Schema(description = "Money put in and taken out of the drawer, oldest first") List<CashMovementDto> movements
) {

    public record PaymentMethodLine(
            @Schema(description = "Payment method code", example = "NEQUI") String method,
            @Schema(description = "How many sales used it") long count,
            BigDecimal amount) {
    }
}
