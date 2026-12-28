package com.sciencebot.pos.payments;

/**
 * State of a payment attempt. {@link #APPROVED} and {@link #MISMATCH} never change again. A failed one
 * ({@link #isFailed()}) only changes when the payer retries in the same checkout: the provider then reports another
 * transaction with the same reference.
 */
public enum PaymentStatus {
    PENDING,
    APPROVED,
    DECLINED,
    VOIDED,
    ERROR,
    /** The provider reported a transaction whose amount or currency differs from the attempt: nothing is applied. */
    MISMATCH;

    /** The transaction ended without charging, so another transaction may still pay the same attempt. */
    public boolean isFailed() {
        return this == DECLINED || this == VOIDED || this == ERROR;
    }
}
