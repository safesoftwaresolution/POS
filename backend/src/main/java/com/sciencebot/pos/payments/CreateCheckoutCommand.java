package com.sciencebot.pos.payments;

import java.math.BigDecimal;

/**
 * Asks for a checkout of {@code amount} (in COP, at most 2 decimals) for something identified by
 * {@code purpose} + {@code purposeId} that belongs to {@code storeId}.
 */
public record CreateCheckoutCommand(String purpose, Long purposeId, Long storeId, BigDecimal amount,
                                    String createdBy) {
}
