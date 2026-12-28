package com.sciencebot.pos.cashregister;

import java.math.BigDecimal;

/**
 * Money put into (IN) or taken out of (OUT) the caller's open drawer, with the reason. A withdrawal is also an expense of
 * the store in finance: {@code category} is the one it goes under there (blank = "Salida de caja"; ignored for IN).
 */
public record CashMovementCommand(CashMovementType type, BigDecimal amount, String reason, String category) {

    public CashMovementCommand(CashMovementType type, BigDecimal amount, String reason) {
        this(type, amount, reason, null);
    }
}
