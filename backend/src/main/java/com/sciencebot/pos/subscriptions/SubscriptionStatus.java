package com.sciencebot.pos.subscriptions;

/** Effective state of a store subscription, computed on every read from the period end and the grace days. */
public enum SubscriptionStatus {
    /** Inside the trial period. */
    TRIALING,
    /** Paid period running, or courtesy without an end. */
    ACTIVE,
    /** Period ended without a new payment; still inside the grace days (everything works, with warnings). */
    PAST_DUE,
    /** Grace ended: the store can only read. */
    READ_ONLY
}
