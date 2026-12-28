package com.sciencebot.pos.cashregister.internal.mappers;

import com.sciencebot.pos.cashregister.CashClosingReportDto;
import com.sciencebot.pos.cashregister.CashMovementDto;
import com.sciencebot.pos.cashregister.internal.entities.CashMovement;
import com.sciencebot.pos.cashregister.CashSessionDto;
import com.sciencebot.pos.cashregister.CashSessionStatus;
import com.sciencebot.pos.cashregister.internal.repositories.CashRegisterReadDao.LiveTotals;
import com.sciencebot.pos.cashregister.internal.repositories.CashRegisterReadDao.SessionRow;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

@Component
public class CashSessionMapper {

    private static final String CASH = "CASH";
    private static final String CREDIT = "CREDIT";

    public CashMovementDto toDto(CashMovement movement) {
        return new CashMovementDto(movement.getId(), movement.getType(), movement.getAmount(), movement.getReason(),
                movement.getCreatedAt());
    }

    /**
     * An OPEN session shows its live numbers; a CLOSED one shows what was frozen when it closed, so nothing that
     * happens later (a return processed in another session) can change a closed session.
     */
    public CashSessionDto toDto(SessionRow row, LiveTotals live, Map<String, BigDecimal> frozen,
                                Duration maxOpen, LocalDateTime now) {
        boolean open = row.status() == CashSessionStatus.OPEN;
        LiveTotals totals = live != null ? live : LiveTotals.empty();
        BigDecimal expected = open ? totals.expectedCash(row.openingFloat()) : row.expectedCash();
        Map<String, BigDecimal> byMethod = open ? totals.byMethod() : (frozen != null ? frozen : Map.of());
        boolean stale = open && row.openedAt().plus(maxOpen).isBefore(now);
        return new CashSessionDto(row.id(), row.userId(), row.username(), row.status(), row.openingFloat(),
                row.openedAt(), row.closedAt(), row.closedByUsername(), expected, row.countedCash(), row.difference(),
                row.note(), stale, byMethod, totals.salesCount(), totals.cashIn(), totals.cashOut());
    }

    /**
     * The closing receipt of a session. Amounts per method come from the session (frozen once closed); the cash
     * breakdown from its live totals; {@code counts} says how many sales used each method.
     */
    public CashClosingReportDto toClosingReport(CashSessionDto session, LiveTotals live, Map<String, Long> counts,
                                                List<CashMovementDto> movements) {
        LiveTotals totals = live != null ? live : LiveTotals.empty();
        Map<String, BigDecimal> byMethod = session.totalByPaymentMethod();
        List<CashClosingReportDto.PaymentMethodLine> nonCash = byMethod.entrySet().stream()
                .filter(e -> !CASH.equals(e.getKey()) && !CREDIT.equals(e.getKey()))
                .map(e -> new CashClosingReportDto.PaymentMethodLine(e.getKey(), counts.getOrDefault(e.getKey(), 0L), e.getValue()))
                .sorted(Comparator.comparing(CashClosingReportDto.PaymentMethodLine::amount).reversed()
                        .thenComparing(CashClosingReportDto.PaymentMethodLine::method))
                .toList();
        return new CashClosingReportDto(session.id(), session.username(), session.closedByUsername(), session.status(),
                session.openedAt(), session.closedAt(), session.openingFloat(), totals.cashSales(),
                totals.cashPayments(), totals.cashRefunds(), session.cashIn(), session.cashOut(),
                session.expectedCash(), session.countedCash(), session.difference(), session.note(),
                session.salesCount(), byMethod.getOrDefault(CREDIT, BigDecimal.ZERO), nonCash, movements);
    }
}
