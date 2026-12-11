package com.sciencebot.pos.cashregister.internal.mappers;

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
import java.util.Map;

@Component
public class CashSessionMapper {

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
}
