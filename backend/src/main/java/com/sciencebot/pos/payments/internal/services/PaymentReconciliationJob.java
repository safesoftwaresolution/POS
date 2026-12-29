package com.sciencebot.pos.payments.internal.services;

import com.sciencebot.pos.payments.internal.entities.PaymentAttempt;
import com.sciencebot.pos.payments.internal.repositories.PaymentAttemptRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Catches up payments whose webhook or return redirect never arrived: PENDING attempts the user already took to the
 * provider (they have a provider transaction id), idle for more than 2 minutes and created in the last 7 days are
 * queried in Wompi and applied. Attempts without a transaction id (checkout abandoned) are never queried. Each
 * attempt runs on its own: the HTTP call happens outside any transaction, the apply is one short transaction, and
 * one failure is logged without stopping the rest.
 */
@Component
@ConditionalOnProperty(name = {"payments.wompi.enabled", "payments.wompi.reconcile.enabled"}, havingValue = "true")
class PaymentReconciliationJob {

    static final Duration IDLE_BEFORE_QUERY = Duration.ofMinutes(2);
    static final Duration MAX_AGE = Duration.ofDays(7);

    private static final Logger log = LoggerFactory.getLogger(PaymentReconciliationJob.class);

    private final PaymentAttemptRepository attempts;
    private final WompiClient client;
    private final PaymentApplier applier;
    private final Clock clock;

    PaymentReconciliationJob(PaymentAttemptRepository attempts, WompiClient client, PaymentApplier applier,
                             Clock clock) {
        this.attempts = attempts;
        this.client = client;
        this.applier = applier;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${payments.wompi.reconcile.interval:300000}")
    public void scheduledRun() {
        try {
            runOnce();
        } catch (Exception ex) {
            log.warn("Conciliación de pagos omitida: {}", ex.getClass().getSimpleName());
        }
    }

    /** @return how many attempts were queried and applied without error in this run */
    int runOnce() {
        LocalDateTime now = LocalDateTime.now(clock);
        List<PaymentAttempt> candidates = attempts.findReconcilable(now.minus(IDLE_BEFORE_QUERY), now.minus(MAX_AGE));
        int processed = 0;
        int failed = 0;
        for (PaymentAttempt candidate : candidates) {
            try {
                reconcile(candidate.getReference(), candidate.getProviderTransactionId());
                processed++;
            } catch (Exception ex) {
                failed++;
                log.warn("No se pudo conciliar el pago {}: {}", candidate.getReference(), ex.getClass().getSimpleName());
            }
        }
        if (processed > 0 || failed > 0) {
            log.info("Conciliación de pagos: {} conciliados, {} con error, {} revisados",
                    processed, failed, candidates.size());
        }
        return processed;
    }

    private void reconcile(String reference, String providerTransactionId) {
        WompiTransaction transaction = client.fetchTransaction(providerTransactionId);
        if (!reference.equals(transaction.reference())) {
            throw new IllegalStateException("La transacción consultada no corresponde a la referencia del intento");
        }
        applier.apply(transaction);
    }
}
