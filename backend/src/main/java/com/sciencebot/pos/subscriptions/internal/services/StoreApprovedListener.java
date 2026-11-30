package com.sciencebot.pos.subscriptions.internal.services;

import com.sciencebot.pos.stores.StoreApprovedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Opens the trial when the SUPER_ADMIN approves a store. A plain (synchronous) listener on purpose: it runs in the
 * approving transaction, so if it fails the approval is rolled back instead of leaving an active store without a
 * subscription.
 */
@Component
class StoreApprovedListener {

    private final SubscriptionServiceImpl subscriptionService;

    StoreApprovedListener(SubscriptionServiceImpl subscriptionService) {
        this.subscriptionService = subscriptionService;
    }

    @EventListener
    void onStoreApproved(StoreApprovedEvent event) {
        subscriptionService.startTrial(event.storeId());
    }
}
