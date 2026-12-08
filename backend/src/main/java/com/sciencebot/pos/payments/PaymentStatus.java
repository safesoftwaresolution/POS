package com.sciencebot.pos.payments;

/** State of a payment attempt. Everything except {@link #PENDING} is final: it never changes again. */
public enum PaymentStatus {
    PENDING,
    APPROVED,
    DECLINED,
    VOIDED,
    ERROR,
    /** The provider reported a transaction whose amount or currency differs from the attempt: nothing is applied. */
    MISMATCH;

    public boolean isFinal() {
        return this != PENDING;
    }
}
