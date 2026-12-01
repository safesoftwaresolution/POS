package com.sciencebot.pos.subscriptions.internal.services;

import com.sciencebot.pos.subscriptions.internal.repositories.StoreSubscriptionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Daily in-app reminders (no email): warns each store once per period when its plan is about to end, when it enters
 * the grace and when it becomes read-only. One cross-store query finds the candidates; each store is then decided
 * in its own transaction by {@link SubscriptionReminders}, so one failure is logged and the others still run. It
 * needs no distributed lock: the per-store row lock plus the "last notified" columns make a repeated or concurrent
 * run send nothing twice.
 */
@Component
@ConditionalOnProperty(name = "subscriptions.reminders.enabled", havingValue = "true", matchIfMissing = true)
class SubscriptionReminderJob {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionReminderJob.class);

    private final StoreSubscriptionRepository subscriptions;
    private final SubscriptionReminders reminders;
    private final SubscriptionPolicy policy;

    SubscriptionReminderJob(StoreSubscriptionRepository subscriptions, SubscriptionReminders reminders,
                            SubscriptionPolicy policy) {
        this.subscriptions = subscriptions;
        this.reminders = reminders;
        this.policy = policy;
    }

    @Scheduled(cron = "${subscriptions.reminders.cron:0 0 8 * * *}")
    public void scheduledRun() {
        try {
            runOnce();
        } catch (Exception ex) {
            log.warn("Avisos diarios de suscripción omitidos: {}", ex.getMessage());
        }
    }

    /** @return how many stores were notified in this run */
    int runOnce() {
        List<Long> candidates = subscriptions.findStoreIdsEndingBefore(
                policy.now().plusDays(SubscriptionReminders.ENDING_SOON_DAYS));
        int notified = 0;
        int failed = 0;
        for (Long storeId : candidates) {
            try {
                if (reminders.remind(storeId) != null) {
                    notified++;
                }
            } catch (Exception ex) {
                failed++;
                log.warn("No se pudo avisar de la suscripción del local {}: {}", storeId, ex.getMessage());
            }
        }
        if (notified > 0 || failed > 0) {
            log.info("Avisos de suscripción: {} locales avisados, {} con error, {} revisados",
                    notified, failed, candidates.size());
        }
        return notified;
    }
}
