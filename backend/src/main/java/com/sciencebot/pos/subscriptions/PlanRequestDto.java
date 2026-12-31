package com.sciencebot.pos.subscriptions;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** A plan the store asked for; the amount is fixed when the request is created. */
public record PlanRequestDto(
        Long id,
        Long storeId,
        String storeName,
        String planCode,
        String planName,
        BillingCycle billingCycle,
        BigDecimal amount,
        PlanRequestStatus status,
        String requestedBy,
        LocalDateTime createdAt,
        String reviewedBy,
        LocalDateTime reviewedAt,
        String paymentReference,
        String rejectionReason,
        PlanPaymentChannel paymentChannel
) {}
