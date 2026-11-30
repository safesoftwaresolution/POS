package com.sciencebot.pos.subscriptions.internal.services;

import com.sciencebot.pos.subscriptions.SubscriptionKind;
import com.sciencebot.pos.subscriptions.SubscriptionStatus;
import com.sciencebot.pos.subscriptions.internal.entities.StoreSubscription;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Time rules of a subscription: the effective status is computed from the period end on every read with an
 * injectable {@link Clock} (no job writes it), and the trial and grace durations come from configuration.
 */
@Component
class SubscriptionPolicy {

    private static final DateTimeFormatter DISPLAY_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final Clock clock;
    private final int trialDays;
    private final int graceDays;

    @Autowired
    SubscriptionPolicy(@Value("${subscriptions.trial-days:8}") int trialDays,
                       @Value("${subscriptions.grace-days:3}") int graceDays) {
        this(Clock.systemDefaultZone(), trialDays, graceDays);
    }

    SubscriptionPolicy(Clock clock, int trialDays, int graceDays) {
        if (trialDays < 0 || graceDays < 0) {
            throw new IllegalArgumentException("subscriptions.trial-days y subscriptions.grace-days no pueden ser negativos.");
        }
        this.clock = clock;
        this.trialDays = trialDays;
        this.graceDays = graceDays;
    }

    /** Day/month/year, the one date format of every subscription notification text. */
    static String formatDate(LocalDateTime date) {
        return date.format(DISPLAY_DATE);
    }

    LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    /** End of a trial that starts at {@code start}: computed from that same instant so the period is exact. */
    LocalDateTime trialEnd(LocalDateTime start) {
        return start.plusDays(trialDays);
    }

    /** Null when the subscription has no end (courtesy): it never enters the grace. */
    LocalDateTime graceEndsAt(StoreSubscription subscription) {
        LocalDateTime end = subscription.getCurrentPeriodEnd();
        return end == null ? null : end.plusDays(graceDays);
    }

    SubscriptionStatus effectiveStatus(StoreSubscription subscription) {
        return effectiveStatus(subscription, now());
    }

    /** Same rules at a given instant, for callers that must decide several things from one single clock read. */
    SubscriptionStatus effectiveStatus(StoreSubscription subscription, LocalDateTime now) {
        LocalDateTime end = subscription.getCurrentPeriodEnd();
        if (end == null) {
            return SubscriptionStatus.ACTIVE;
        }
        if (now.isBefore(end)) {
            return subscription.getKind() == SubscriptionKind.TRIAL ? SubscriptionStatus.TRIALING : SubscriptionStatus.ACTIVE;
        }
        if (now.isBefore(end.plusDays(graceDays))) {
            return SubscriptionStatus.PAST_DUE;
        }
        return SubscriptionStatus.READ_ONLY;
    }
}
