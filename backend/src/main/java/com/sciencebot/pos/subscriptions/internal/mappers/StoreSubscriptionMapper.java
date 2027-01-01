package com.sciencebot.pos.subscriptions.internal.mappers;

import com.sciencebot.pos.subscriptions.PlanRequestDto;
import com.sciencebot.pos.subscriptions.StoreSubscriptionDto;
import com.sciencebot.pos.subscriptions.SubscriptionStatus;
import com.sciencebot.pos.subscriptions.internal.entities.StoreSubscription;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Component
public class StoreSubscriptionMapper {

    /** The effective status, the grace end, the plan code and whether online payment is available are computed or read by the caller. */
    public StoreSubscriptionDto toDto(StoreSubscription entity, SubscriptionStatus status, String planCode,
                                      LocalDateTime graceEndsAt, PlanRequestDto pendingRequest,
                                      boolean onlinePaymentAvailable) {
        return new StoreSubscriptionDto(
                entity.getStoreId(),
                status,
                entity.getKind(),
                planCode,
                entity.getCurrentPeriodStart(),
                entity.getCurrentPeriodEnd(),
                graceEndsAt,
                pendingRequest,
                onlinePaymentAvailable);
    }
}
