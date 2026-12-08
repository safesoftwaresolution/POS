package com.sciencebot.pos.cashregister;

import java.math.BigDecimal;

/** Closes a session with the cash physically counted; the note is required when it differs from the expected cash. */
public record CloseCashSessionCommand(BigDecimal countedCash, String note) {
}
