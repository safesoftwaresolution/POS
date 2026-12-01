package com.sciencebot.pos.subscriptions;

import java.time.LocalDateTime;

/** An APPROVED plan request whose payment reference equals the one being checked; {@code reviewedAt} is the approval time. */
public record ReferenceMatchDto(
        Long requestId,
        Long storeId,
        String storeName,
        String planCode,
        String planName,
        BillingCycle billingCycle,
        LocalDateTime reviewedAt
) {}
