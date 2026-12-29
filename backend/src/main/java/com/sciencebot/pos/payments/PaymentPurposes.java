package com.sciencebot.pos.payments;

/** What a payment attempt pays for. Today only plan requests are charged online. */
public final class PaymentPurposes {

    /** The paid thing is a {@code plan_requests} row; {@code purposeId} is its id. */
    public static final String PLAN_REQUEST = "PLAN_REQUEST";

    private PaymentPurposes() {
    }
}
