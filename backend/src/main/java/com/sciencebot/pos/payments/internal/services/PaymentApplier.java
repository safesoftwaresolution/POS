package com.sciencebot.pos.payments.internal.services;

import com.sciencebot.pos.payments.PaymentApprovedEvent;
import com.sciencebot.pos.payments.PaymentStatus;
import com.sciencebot.pos.payments.PaymentSyncDto;
import com.sciencebot.pos.payments.internal.entities.PaymentAttempt;
import com.sciencebot.pos.payments.internal.mappers.PaymentAttemptMapper;
import com.sciencebot.pos.payments.internal.repositories.PaymentAttemptRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;

/**
 * The single path that applies a provider transaction to its attempt (webhook, return from the provider and
 * reconciliation job). One short transaction, never an HTTP call inside it. The first read is a write lock on the
 * attempt, so concurrent applies of the same payment run one after the other and the loser finds a final state.
 */
@Component
class PaymentApplier {

    private static final Logger log = LoggerFactory.getLogger(PaymentApplier.class);

    private final PaymentAttemptRepository attempts;
    private final PaymentAttemptMapper mapper;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    PaymentApplier(PaymentAttemptRepository attempts, PaymentAttemptMapper mapper, ApplicationEventPublisher events,
                   Clock clock) {
        this.attempts = attempts;
        this.mapper = mapper;
        this.events = events;
        this.clock = clock;
    }

    /**
     * @return the attempt as it ended up, or empty when the transaction's reference is not an attempt of ours
     */
    @Transactional
    Optional<PaymentSyncDto> apply(WompiTransaction transaction) {
        Optional<PaymentAttempt> locked = attempts.lockByReference(transaction.reference());
        if (locked.isEmpty()) {
            return Optional.empty();
        }
        PaymentAttempt attempt = locked.get();
        if (attempt.getStatus().isFinal()) {
            return Optional.of(mapper.toSyncDto(attempt));
        }
        LocalDateTime now = LocalDateTime.now(clock);
        attempt.setProviderTransactionId(transaction.id());
        attempt.setPaymentMethodType(truncate(transaction.paymentMethodType(), 30));
        attempt.setStatusMessage(truncate(transaction.statusMessage(), 255));
        attempt.setUpdatedAt(now);

        PaymentStatus reported = transaction.paymentStatus();
        if (reported == PaymentStatus.PENDING) {
            attempts.save(attempt);
            return Optional.of(mapper.toSyncDto(attempt));
        }
        if (transaction.amountInCents() != attempt.getAmountInCents()
                || !attempt.getCurrency().equals(transaction.currency())) {
            attempt.setStatus(PaymentStatus.MISMATCH);
            attempt.setFinalizedAt(now);
            log.error("Pago {} con monto o moneda distintos al intento (intento: {} {}, Wompi: {} {}). "
                            + "No se aplica nada; revisar a mano la transacción {}.",
                    attempt.getReference(), attempt.getAmountInCents(), attempt.getCurrency(),
                    transaction.amountInCents(), transaction.currency(), transaction.id());
            attempts.save(attempt);
            return Optional.of(mapper.toSyncDto(attempt));
        }
        attempt.setStatus(reported);
        attempt.setFinalizedAt(now);
        attempts.save(attempt);
        if (reported == PaymentStatus.APPROVED) {
            // Synchronous listener, same transaction: the attempt and what the payment buys commit together or not at all.
            events.publishEvent(new PaymentApprovedEvent(attempt.getReference(), attempt.getPurpose(),
                    attempt.getPurposeId(), attempt.getStoreId(), attempt.getAmountInCents(), transaction.id()));
        }
        return Optional.of(mapper.toSyncDto(attempt));
    }

    private static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
