package com.sciencebot.pos.subscriptions.internal.services;

import com.sciencebot.pos.subscriptions.internal.repositories.StoreSubscriptionRepository;
import com.sciencebot.pos.subscriptions.internal.services.SubscriptionReminders.ReminderState;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The loop of the daily job: the candidate window, one failure not stopping the rest, and the enable switch. */
class SubscriptionReminderJobTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 8, 8, 0, 0);

    private final StoreSubscriptionRepository subscriptions = mock(StoreSubscriptionRepository.class);
    private final SubscriptionReminders reminders = mock(SubscriptionReminders.class);
    private final SubscriptionPolicy policy =
            new SubscriptionPolicy(Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC), 8, 3);
    private final SubscriptionReminderJob job = new SubscriptionReminderJob(subscriptions, reminders, policy);

    @Test
    void runOnce_asksForTheStoresEndingWithinTwoDays_andCountsTheOnesNotified() {
        when(subscriptions.findStoreIdsEndingBefore(NOW.plusDays(2))).thenReturn(List.of(1L, 2L, 3L));
        when(reminders.remind(1L)).thenReturn(ReminderState.ENDING_SOON);
        when(reminders.remind(2L)).thenReturn(null);
        when(reminders.remind(3L)).thenReturn(ReminderState.READ_ONLY);

        assertEquals(2, job.runOnce());

        verify(subscriptions).findStoreIdsEndingBefore(NOW.plusDays(2));
    }

    @Test
    void oneStoreFailing_doesNotStopTheNextOnes() {
        when(subscriptions.findStoreIdsEndingBefore(NOW.plusDays(2))).thenReturn(List.of(1L, 2L, 3L));
        when(reminders.remind(1L)).thenThrow(new IllegalStateException("boom"));
        when(reminders.remind(2L)).thenReturn(ReminderState.PAST_DUE);
        when(reminders.remind(3L)).thenReturn(ReminderState.PAST_DUE);

        assertEquals(2, job.runOnce());

        verify(reminders).remind(1L);
        verify(reminders).remind(2L);
        verify(reminders).remind(3L);
    }

    @Test
    void scheduledRun_neverThrows_evenWhenTheCandidateQueryFails() {
        when(subscriptions.findStoreIdsEndingBefore(NOW.plusDays(2))).thenThrow(new IllegalStateException("db down"));

        assertDoesNotThrow(job::scheduledRun);
    }

    @Test
    void scheduledRun_callsRunOnce() {
        when(subscriptions.findStoreIdsEndingBefore(NOW.plusDays(2))).thenReturn(List.of(5L));

        job.scheduledRun();

        verify(reminders).remind(5L);
    }

    private ApplicationContextRunner runner() {
        return new ApplicationContextRunner()
                .withBean(StoreSubscriptionRepository.class, () -> subscriptions)
                .withBean(SubscriptionReminders.class, () -> reminders)
                .withBean(SubscriptionPolicy.class, () -> policy)
                .withUserConfiguration(SubscriptionReminderJob.class);
    }

    @Test
    void theJobIsNotCreated_whenRemindersAreDisabled() {
        runner().withPropertyValues("subscriptions.reminders.enabled=false")
                .run(context -> assertFalse(context.containsBean("subscriptionReminderJob")));
    }

    @Test
    void theJobIsCreated_whenEnabledOrWhenThePropertyIsMissing() {
        runner().withPropertyValues("subscriptions.reminders.enabled=true")
                .run(context -> assertTrue(context.containsBean("subscriptionReminderJob")));
        runner().run(context -> assertTrue(context.containsBean("subscriptionReminderJob")));
    }
}
