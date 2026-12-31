package com.sciencebot.pos.subscriptions.internal.mappers;

import com.sciencebot.pos.payments.PaymentStatus;
import com.sciencebot.pos.payments.PaymentSyncDto;
import com.sciencebot.pos.subscriptions.PlanPaymentSyncDto;
import com.sciencebot.pos.subscriptions.PlanRequestDto;
import com.sciencebot.pos.subscriptions.PlanRequestPageDto;
import com.sciencebot.pos.subscriptions.ReferenceMatchDto;
import com.sciencebot.pos.subscriptions.PlanRequestStatus;
import com.sciencebot.pos.subscriptions.internal.entities.PlanRequest;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Component;

@Component
public class PlanRequestMapper {

    /** The store and plan names live in the stores module: the caller resolves them through its facade. */
    public PlanRequestDto toDto(PlanRequest entity, String storeName, String planName) {
        return new PlanRequestDto(
                entity.getId(),
                entity.getStoreId(),
                storeName,
                entity.getPlanCode(),
                planName,
                entity.getBillingCycle(),
                entity.getAmount(),
                entity.getStatus(),
                entity.getRequestedBy(),
                entity.getCreatedAt(),
                entity.getReviewedBy(),
                entity.getReviewedAt(),
                entity.getPaymentReference(),
                entity.getRejectionReason(),
                entity.getPaymentChannel());
    }

    public ReferenceMatchDto toReferenceMatch(PlanRequest entity, String storeName, String planName) {
        return new ReferenceMatchDto(
                entity.getId(),
                entity.getStoreId(),
                storeName,
                entity.getPlanCode(),
                planName,
                entity.getBillingCycle(),
                entity.getReviewedAt());
    }

    /** The payment as the provider reported it plus the state of the plan request it pays (null when it is gone). */
    public PlanPaymentSyncDto toPaymentSync(PaymentSyncDto payment, PlanRequest request) {
        // The approval by payment stores the provider's transaction id as the payment reference of the request.
        boolean applied = payment.status() == PaymentStatus.APPROVED && request != null
                && request.getStatus() == PlanRequestStatus.APPROVED
                && payment.providerTransactionId() != null
                && payment.providerTransactionId().equals(request.getPaymentReference());
        return new PlanPaymentSyncDto(payment.reference(), payment.status(), payment.statusMessage(),
                request == null ? null : request.getStatus(), applied);
    }

    /** Flat page: see {@link PlanRequestPageDto}. */
    public PlanRequestPageDto toPage(Page<PlanRequestDto> page) {
        return new PlanRequestPageDto(page.getContent(), page.getTotalElements(), page.getTotalPages(),
                page.getNumber(), page.getSize());
    }
}
