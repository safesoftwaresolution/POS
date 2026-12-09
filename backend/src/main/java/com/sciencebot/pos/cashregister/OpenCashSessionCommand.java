package com.sciencebot.pos.cashregister;

import java.math.BigDecimal;

/** Opens the caller's cash session with the cash already in the drawer. */
public record OpenCashSessionCommand(BigDecimal openingFloat) {
}
