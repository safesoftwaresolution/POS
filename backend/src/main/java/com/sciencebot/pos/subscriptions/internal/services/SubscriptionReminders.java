package com.sciencebot.pos.subscriptions.internal.services;

import com.sciencebot.pos.notifications.CreateNotificationCommand;
import com.sciencebot.pos.notifications.NotificationFacade;
import com.sciencebot.pos.stores.PlanStoreResolver;
import com.sciencebot.pos.subscriptions.SubscriptionKind;
import com.sciencebot.pos.subscriptions.SubscriptionStatus;
import com.sciencebot.pos.subscriptions.internal.entities.StoreSubscription;
import com.sciencebot.pos.subscriptions.internal.repositories.StoreSubscriptionRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * Reminder decision for ONE store, run in its own transaction by {@link SubscriptionReminderJob}. It takes the row
 * lock first and decides from the locked row with a single clock read, so a concurrent approval or manual period
 * change (which also lock the row, and reset the two "last notified" columns) can never be overwritten by a stale
 * copy. It writes only {@code last_notified_state} and {@code last_notified_period_end}.
 */
@Component
class SubscriptionReminders {

    /** Reminder states, from least to most severe; the value is what is stored in {@code last_notified_state}. */
    enum ReminderState {
        ENDING_SOON, PAST_DUE, READ_ONLY
    }

    static final int ENDING_SOON_DAYS = 2;
    private static final String PLAN_PAGE = "/plan";

    private final StoreSubscriptionRepository subscriptions;
    private final SubscriptionPolicy policy;
    private final NotificationFacade notificationFacade;
    private final PlanStoreResolver planStores;

    SubscriptionReminders(StoreSubscriptionRepository subscriptions, SubscriptionPolicy policy,
                          NotificationFacade notificationFacade, PlanStoreResolver planStores) {
        this.subscriptions = subscriptions;
        this.policy = policy;
        this.notificationFacade = notificationFacade;
        this.planStores = planStores;
    }

    /**
     * @return the state notified, or null when nothing was sent (nothing to warn about, courtesy without an end,
     * the store has no subscription, or that state was already notified for the current period)
     */
    @Transactional
    public ReminderState remind(Long storeId) {
        if (planStores.inheritsPlan(storeId)) {
            return null; // a branch's own row is not what applies to it; the main store gets the warning
        }
        StoreSubscription subscription = subscriptions.findByIdForUpdate(storeId).orElse(null);
        if (subscription == null || subscription.getCurrentPeriodEnd() == null) {
            return null;
        }
        LocalDateTime end = subscription.getCurrentPeriodEnd();
        LocalDateTime now = policy.now();

        ReminderState state = stateAt(subscription, now);
        if (state == null || alreadyNotified(subscription, state, end)) {
            return null;
        }
        notificationFacade.createNotification(notificationFor(storeId, subscription, state));
        subscription.setLastNotifiedState(state.name());
        subscription.setLastNotifiedPeriodEnd(end);
        return state;
    }

    private ReminderState stateAt(StoreSubscription subscription, LocalDateTime now) {
        SubscriptionStatus status = policy.effectiveStatus(subscription, now);
        return switch (status) {
            case READ_ONLY -> ReminderState.READ_ONLY;
            case PAST_DUE -> ReminderState.PAST_DUE;
            case TRIALING, ACTIVE -> subscription.getCurrentPeriodEnd().isAfter(now.plusDays(ENDING_SOON_DAYS))
                    ? null : ReminderState.ENDING_SOON;
        };
    }

    private static boolean alreadyNotified(StoreSubscription subscription, ReminderState state, LocalDateTime end) {
        return state.name().equals(subscription.getLastNotifiedState())
                && end.equals(subscription.getLastNotifiedPeriodEnd());
    }

    private CreateNotificationCommand notificationFor(Long storeId, StoreSubscription subscription, ReminderState state) {
        String endDate = SubscriptionPolicy.formatDate(subscription.getCurrentPeriodEnd());
        return switch (state) {
            case ENDING_SOON -> subscription.getKind() == SubscriptionKind.TRIAL
                    ? new CreateNotificationCommand(storeId, "SUBSCRIPTION_ENDING_SOON",
                    "Tu período de prueba termina pronto",
                    "Tu prueba vence el " + endDate + ". Solicita un plan en Mi plan para seguir operando.", PLAN_PAGE)
                    : new CreateNotificationCommand(storeId, "SUBSCRIPTION_ENDING_SOON",
                    "Tu plan vence pronto",
                    "Tu plan vence el " + endDate + ". Renuévalo en Mi plan.", PLAN_PAGE);
            case PAST_DUE -> new CreateNotificationCommand(storeId, "SUBSCRIPTION_PAST_DUE",
                    "Tu plan venció",
                    "Tienes hasta el " + SubscriptionPolicy.formatDate(policy.graceEndsAt(subscription))
                            + " para renovarlo antes de que el local quede en solo lectura.", PLAN_PAGE);
            case READ_ONLY -> new CreateNotificationCommand(storeId, "SUBSCRIPTION_READ_ONLY",
                    "Tu local está en solo lectura",
                    "Puedes consultar tu información, pero no registrar operaciones. Renueva tu plan en Mi plan.",
                    PLAN_PAGE);
        };
    }
}
