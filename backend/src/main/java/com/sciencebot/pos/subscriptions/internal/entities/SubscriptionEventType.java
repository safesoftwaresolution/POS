package com.sciencebot.pos.subscriptions.internal.entities;

/** Kinds of rows in {@code subscription_events}; every subscription change writes one in the same transaction. */
public enum SubscriptionEventType {
    BACKFILLED,
    TRIAL_STARTED,
    PLAN_REQUESTED,
    REQUEST_CANCELED,
    REQUEST_APPROVED,
    REQUEST_REJECTED,
    PERIOD_SET
}
