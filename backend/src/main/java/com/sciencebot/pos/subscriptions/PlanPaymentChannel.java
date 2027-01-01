package com.sciencebot.pos.subscriptions;

/** How the store chose to pay a plan request when it created it. */
public enum PlanPaymentChannel {
    /** Through the online checkout: nobody has to contact the store. */
    ONLINE,
    /** With the help of the support team, outside the system. */
    SUPPORT
}
