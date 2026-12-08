package com.sciencebot.pos.subscriptions;

import com.sciencebot.pos.payments.PaymentStatus;

/**
 * What the store sees when it comes back from the payment page: the state of the payment as the provider reported it
 * and the state of the plan request it pays ({@code APPROVED} once the payment was applied).
 */
public record PlanPaymentSyncDto(
        String reference,
        PaymentStatus status,
        String statusMessage,
        PlanRequestStatus planRequestStatus
) {}
