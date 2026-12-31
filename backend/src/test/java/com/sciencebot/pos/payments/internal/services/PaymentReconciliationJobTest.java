package com.sciencebot.pos.payments.internal.services;

import com.sciencebot.pos.payments.PaymentProviderUnavailableException;
import com.sciencebot.pos.payments.internal.entities.PaymentAttempt;
import com.sciencebot.pos.payments.internal.repositories.PaymentAttemptRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentReconciliationJobTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-04T12:00:00Z"), ZoneOffset.UTC);

    @Mock private PaymentAttemptRepository attempts;
    @Mock private WompiClient client;
    @Mock private PaymentApplier applier;

    private PaymentReconciliationJob job;

    @BeforeEach
    void setUp() {
        job = new PaymentReconciliationJob(attempts, client, applier, CLOCK);
    }

    private static PaymentAttempt attempt(String reference, String txId) {
        PaymentAttempt a = new PaymentAttempt();
        a.setReference(reference);
        a.setProviderTransactionId(txId);
        return a;
    }

    private static WompiTransaction tx(String id, String reference) {
        return new WompiTransaction(id, reference, "APPROVED", 100, "COP", null, null);
    }

    @Test
    void asksTheRepositoryForAttemptsIdleTwoMinutesAndCreatedInTheLastSevenDays() {
        when(attempts.findReconcilable(any(), any())).thenReturn(List.of());

        job.runOnce();

        LocalDateTime now = LocalDateTime.now(CLOCK);
        verify(attempts).findReconcilable(now.minusMinutes(2), now.minusDays(7));
    }

    @Test
    void queriesEachEligibleAttemptByItsTransactionId_andAppliesIt() {
        when(attempts.findReconcilable(any(), any())).thenReturn(List.of(attempt("R1", "TX-1"), attempt("R2", "TX-2")));
        when(client.fetchTransaction("TX-1")).thenReturn(tx("TX-1", "R1"));
        when(client.fetchTransaction("TX-2")).thenReturn(tx("TX-2", "R2"));
        when(applier.apply(any())).thenReturn(Optional.empty());

        assertEquals(2, job.runOnce());

        verify(applier).apply(tx("TX-1", "R1"));
        verify(applier).apply(tx("TX-2", "R2"));
    }

    @Test
    void oneFailureIsLogged_andDoesNotStopTheOthers() {
        when(attempts.findReconcilable(any(), any())).thenReturn(
                List.of(attempt("R1", "TX-1"), attempt("R2", "TX-2"), attempt("R3", "TX-3")));
        when(client.fetchTransaction("TX-1")).thenThrow(new PaymentProviderUnavailableException("down"));
        when(client.fetchTransaction("TX-2")).thenReturn(tx("TX-2", "R2"));
        when(client.fetchTransaction("TX-3")).thenReturn(tx("TX-3", "R3"));
        when(applier.apply(tx("TX-2", "R2"))).thenThrow(new IllegalStateException("boom"));
        when(applier.apply(tx("TX-3", "R3"))).thenReturn(Optional.empty());

        assertEquals(1, job.runOnce());

        verify(applier).apply(tx("TX-3", "R3"));
    }

    @Test
    void aTransactionWithAnotherReference_isNotApplied() {
        when(attempts.findReconcilable(any(), any())).thenReturn(List.of(attempt("R1", "TX-1")));
        when(client.fetchTransaction("TX-1")).thenReturn(tx("TX-1", "SOMETHING-ELSE"));

        assertEquals(0, job.runOnce());

        verify(applier, never()).apply(any());
    }
}
