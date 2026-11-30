package com.sciencebot.pos.subscriptions;

/** How the current period of a store subscription was obtained. */
public enum SubscriptionKind {
    /** Free trial opened when the store was approved. */
    TRIAL,
    /** Period activated by the SUPER_ADMIN after the payment was confirmed outside the system. */
    PAID,
    /** Courtesy granted by the platform; without an end it never expires. */
    COURTESY
}
