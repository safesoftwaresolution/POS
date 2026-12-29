package com.sciencebot.pos.subscriptions;

import java.time.LocalDateTime;

/**
 * Subscription of one store. {@code status} is the effective state at the moment of the read;
 * {@code currentPeriodEnd} and {@code graceEndsAt} are null for a courtesy without an end.
 * {@code onlinePaymentAvailable} tells whether the store can pay its pending request online (Wompi enabled).
 */
public record StoreSubscriptionDto(
        Long storeId,
        SubscriptionStatus status,
        SubscriptionKind kind,
        String planCode,
        LocalDateTime currentPeriodStart,
        LocalDateTime currentPeriodEnd,
        LocalDateTime graceEndsAt,
        PlanRequestDto pendingRequest,
        boolean onlinePaymentAvailable
) {}
