package com.sciencebot.pos.stores;

/**
 * Published, inside the approving transaction, when a store goes from PENDING_VERIFICATION to ACTIVE.
 * Listeners that run synchronously share that transaction: if they fail, the approval is rolled back.
 */
public record StoreApprovedEvent(Long storeId, String storeName) {}
