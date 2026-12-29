package com.sciencebot.pos.subscriptions;

import com.sciencebot.pos.payments.PaymentStatus;

/**
 * What the store sees when it comes back from the payment page: the state of the payment as the provider reported it
 * and the state of the plan request it pays. {@code paymentApplied} is true only when THIS payment approved the request:
 * an approved payment can be left unapplied (canceled request, or a request already paid by another payment).
 */
public record PlanPaymentSyncDto(
        String reference,
        PaymentStatus status,
        String statusMessage,
        PlanRequestStatus planRequestStatus,
        boolean paymentApplied
) {}
