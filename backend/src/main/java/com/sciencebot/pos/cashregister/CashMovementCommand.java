package com.sciencebot.pos.cashregister;

import java.math.BigDecimal;

/** Money put into (IN) or taken out of (OUT) the caller's open drawer, with the reason. */
public record CashMovementCommand(CashMovementType type, BigDecimal amount, String reason) {
}
