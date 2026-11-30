package com.sciencebot.pos.subscriptions;

import java.time.LocalDateTime;

/**
 * Subscription of one store. {@code status} is the effective state at the moment of the read;
 * {@code currentPeriodEnd} and {@code graceEndsAt} are null for a courtesy without an end.
 */
public record StoreSubscriptionDto(
        Long storeId,
        SubscriptionStatus status,
        SubscriptionKind kind,
        String planCode,
        LocalDateTime currentPeriodStart,
        LocalDateTime currentPeriodEnd,
        LocalDateTime graceEndsAt,
        PlanRequestDto pendingRequest
) {}
