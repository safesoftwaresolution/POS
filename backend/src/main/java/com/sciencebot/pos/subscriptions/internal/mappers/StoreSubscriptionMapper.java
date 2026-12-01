package com.sciencebot.pos.subscriptions.internal.mappers;

import com.sciencebot.pos.subscriptions.PlanRequestDto;
import com.sciencebot.pos.subscriptions.StoreSubscriptionDto;
import com.sciencebot.pos.subscriptions.SubscriptionStatus;
import com.sciencebot.pos.subscriptions.internal.entities.StoreSubscription;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Component
public class StoreSubscriptionMapper {

    /** The effective status, the grace end and the plan code are computed or read by the caller. */
    public StoreSubscriptionDto toDto(StoreSubscription entity, SubscriptionStatus status, String planCode,
                                      LocalDateTime graceEndsAt, PlanRequestDto pendingRequest) {
        return new StoreSubscriptionDto(
                entity.getStoreId(),
                status,
                entity.getKind(),
                planCode,
                entity.getCurrentPeriodStart(),
                entity.getCurrentPeriodEnd(),
                graceEndsAt,
                pendingRequest);
    }
}
