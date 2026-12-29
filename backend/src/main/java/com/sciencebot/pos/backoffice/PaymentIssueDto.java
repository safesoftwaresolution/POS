package com.sciencebot.pos.backoffice;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * An online payment somebody has to review by hand: the provider charged it, or may have, and it activated no plan.
 * {@code amount} is what the store was asked to pay (with {@code AMOUNT_MISMATCH} the provider reported something
 * else). {@code requestStatus} is null when the plan request no longer exists.
 */
public record PaymentIssueDto(
        String reference,
        String transactionId,
        Long storeId,
        String storeName,
        BigDecimal amount,
        String environment,
        LocalDateTime finalizedAt,
        Reason reason,
        String requestStatus
) {
    public enum Reason {
        AMOUNT_MISMATCH,
        REQUEST_MISSING,
        REQUEST_NOT_APPROVED,
        APPROVED_BY_ANOTHER_PAYMENT
    }
}
