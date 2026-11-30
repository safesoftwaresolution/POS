package com.sciencebot.pos.subscriptions.internal.services;

import com.sciencebot.pos.subscriptions.SubscriptionKind;
import com.sciencebot.pos.subscriptions.SubscriptionStatus;
import com.sciencebot.pos.subscriptions.internal.entities.StoreSubscription;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Effective status of a subscription: every boundary of the period and of the grace days. */
class SubscriptionPolicyTest {

    private static final LocalDateTime END = LocalDateTime.of(2026, 12, 10, 10, 0, 0);
    private static final LocalDateTime GRACE_END = END.plusDays(3);

    private static SubscriptionPolicy policyAt(LocalDateTime now) {
        return new SubscriptionPolicy(Clock.fixed(now.toInstant(ZoneOffset.UTC), ZoneOffset.UTC), 8, 3);
    }

    private static StoreSubscription subscription(SubscriptionKind kind, LocalDateTime end) {
        StoreSubscription s = new StoreSubscription();
        s.setStoreId(1L);
        s.setKind(kind);
        s.setCurrentPeriodStart(END.minusDays(8));
        s.setCurrentPeriodEnd(end);
        return s;
    }

    @Test
    void trial_isTrialingUntilTheLastSecondBeforeTheEnd() {
        StoreSubscription trial = subscription(SubscriptionKind.TRIAL, END);

        assertEquals(SubscriptionStatus.TRIALING, policyAt(END.minusSeconds(1)).effectiveStatus(trial));
        assertEquals(SubscriptionStatus.PAST_DUE, policyAt(END).effectiveStatus(trial));
    }

    @Test
    void paid_isActiveUntilTheEnd_thenPastDueForTheGraceDays_thenReadOnly() {
        StoreSubscription paid = subscription(SubscriptionKind.PAID, END);

        assertEquals(SubscriptionStatus.ACTIVE, policyAt(END.minusSeconds(1)).effectiveStatus(paid));
        assertEquals(SubscriptionStatus.PAST_DUE, policyAt(END).effectiveStatus(paid));
        assertEquals(SubscriptionStatus.PAST_DUE, policyAt(GRACE_END.minusSeconds(1)).effectiveStatus(paid));
        assertEquals(SubscriptionStatus.READ_ONLY, policyAt(GRACE_END).effectiveStatus(paid));
        assertEquals(SubscriptionStatus.READ_ONLY, policyAt(GRACE_END.plusDays(400)).effectiveStatus(paid));
    }

    @Test
    void trial_alsoGetsTheGraceDaysAndThenReadOnly() {
        StoreSubscription trial = subscription(SubscriptionKind.TRIAL, END);

        assertEquals(SubscriptionStatus.PAST_DUE, policyAt(GRACE_END.minusSeconds(1)).effectiveStatus(trial));
        assertEquals(SubscriptionStatus.READ_ONLY, policyAt(GRACE_END).effectiveStatus(trial));
    }

    @Test
    void courtesyWithoutEnd_isAlwaysActiveAndHasNoGraceEnd() {
        StoreSubscription courtesy = subscription(SubscriptionKind.COURTESY, null);
        SubscriptionPolicy farFuture = policyAt(END.plusYears(50));

        assertEquals(SubscriptionStatus.ACTIVE, farFuture.effectiveStatus(courtesy));
        assertNull(farFuture.graceEndsAt(courtesy));
    }

    @Test
    void courtesyWithAnEnd_followsTheDatesAndIsNeverTrialing() {
        StoreSubscription courtesy = subscription(SubscriptionKind.COURTESY, END);

        assertEquals(SubscriptionStatus.ACTIVE, policyAt(END.minusSeconds(1)).effectiveStatus(courtesy));
        assertEquals(SubscriptionStatus.PAST_DUE, policyAt(END).effectiveStatus(courtesy));
        assertEquals(SubscriptionStatus.READ_ONLY, policyAt(GRACE_END).effectiveStatus(courtesy));
    }

    @Test
    void graceEndsAt_isTheEndPlusTheGraceDays() {
        assertEquals(GRACE_END, policyAt(END).graceEndsAt(subscription(SubscriptionKind.PAID, END)));
    }

    @Test
    void trialEnd_isNowPlusTheConfiguredTrialDays_andGraceDaysAreConfigurable() {
        SubscriptionPolicy policy = new SubscriptionPolicy(
                Clock.fixed(END.toInstant(ZoneOffset.UTC), ZoneOffset.UTC), 5, 1);

        assertEquals(END, policy.now());
        assertEquals(END.plusDays(5), policy.trialEnd(policy.now()));
        assertEquals(SubscriptionStatus.PAST_DUE,
                new SubscriptionPolicy(Clock.fixed(END.plusHours(23).toInstant(ZoneOffset.UTC), ZoneOffset.UTC), 5, 1)
                        .effectiveStatus(subscription(SubscriptionKind.PAID, END)));
        assertEquals(SubscriptionStatus.READ_ONLY,
                new SubscriptionPolicy(Clock.fixed(END.plusDays(1).toInstant(ZoneOffset.UTC), ZoneOffset.UTC), 5, 1)
                        .effectiveStatus(subscription(SubscriptionKind.PAID, END)));
    }

    @Test
    void negativeDays_areRefusedAtStartup() {
        assertThrows(IllegalArgumentException.class, () -> new SubscriptionPolicy(Clock.systemDefaultZone(), -1, 3));
        assertThrows(IllegalArgumentException.class, () -> new SubscriptionPolicy(Clock.systemDefaultZone(), 8, -1));
    }
}
