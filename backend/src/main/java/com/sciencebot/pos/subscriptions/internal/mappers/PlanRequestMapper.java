package com.sciencebot.pos.subscriptions.internal.mappers;

import com.sciencebot.pos.subscriptions.PlanRequestDto;
import com.sciencebot.pos.subscriptions.PlanRequestPageDto;
import com.sciencebot.pos.subscriptions.ReferenceMatchDto;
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
                entity.getRejectionReason());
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

    /** Flat page: see {@link PlanRequestPageDto}. */
    public PlanRequestPageDto toPage(Page<PlanRequestDto> page) {
        return new PlanRequestPageDto(page.getContent(), page.getTotalElements(), page.getTotalPages(),
                page.getNumber(), page.getSize());
    }
}
