package com.sciencebot.pos.subscriptions.internal.services;

import com.sciencebot.pos.notifications.CreateNotificationCommand;
import com.sciencebot.pos.notifications.NotificationFacade;
import com.sciencebot.pos.subscriptions.SubscriptionKind;
import com.sciencebot.pos.subscriptions.internal.entities.StoreSubscription;
import com.sciencebot.pos.subscriptions.internal.repositories.StoreSubscriptionRepository;
import com.sciencebot.pos.subscriptions.internal.services.SubscriptionReminders.ReminderState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The reminder decision of one store: which state, once per period, texts and what it must never touch. */
class SubscriptionRemindersTest {

    private static final Long STORE = 7L;
    private static final LocalDateTime END = LocalDateTime.of(2026, 12, 10, 10, 0, 0);
    private static final LocalDateTime START = END.minusDays(8);

    private StoreSubscriptionRepository subscriptions;
    private NotificationFacade notifications;

    @BeforeEach
    void setUp() {
        subscriptions = mock(StoreSubscriptionRepository.class);
        notifications = mock(NotificationFacade.class);
    }

    private SubscriptionReminders remindersAt(LocalDateTime now) {
        SubscriptionPolicy policy = new SubscriptionPolicy(Clock.fixed(now.toInstant(ZoneOffset.UTC), ZoneOffset.UTC), 8, 3);
        return new SubscriptionReminders(subscriptions, policy, notifications, storeId -> storeId);
    }

    private StoreSubscription subscription(SubscriptionKind kind, LocalDateTime end) {
        StoreSubscription s = new StoreSubscription();
        s.setStoreId(STORE);
        s.setKind(kind);
        s.setCurrentPeriodStart(START);
        s.setCurrentPeriodEnd(end);
        s.setCreatedAt(START);
        s.setUpdatedAt(START);
        when(subscriptions.findByIdForUpdate(STORE)).thenReturn(Optional.of(s));
        return s;
    }

    private CreateNotificationCommand sent() {
        ArgumentCaptor<CreateNotificationCommand> captor = ArgumentCaptor.forClass(CreateNotificationCommand.class);
        verify(notifications).createNotification(captor.capture());
        return captor.getValue();
    }

    @Test
    void justOutsideTheTwoDayWindow_sendsNothing() {
        StoreSubscription s = subscription(SubscriptionKind.TRIAL, END);

        assertNull(remindersAt(END.minusDays(2).minusSeconds(1)).remind(STORE));

        verifyNoInteractions(notifications);
        assertNull(s.getLastNotifiedState());
        assertNull(s.getLastNotifiedPeriodEnd());
    }

    @Test
    void exactlyTwoDaysBeforeTheEnd_sendsEndingSoon_andRecordsStateAndPeriod() {
        StoreSubscription s = subscription(SubscriptionKind.TRIAL, END);

        assertEquals(ReminderState.ENDING_SOON, remindersAt(END.minusDays(2)).remind(STORE));

        CreateNotificationCommand command = sent();
        assertEquals(STORE, command.storeId());
        assertEquals("SUBSCRIPTION_ENDING_SOON", command.type());
        assertEquals("/plan", command.linkPath());
        assertEquals("ENDING_SOON", s.getLastNotifiedState());
        assertEquals(END, s.getLastNotifiedPeriodEnd());
    }

    @Test
    void trialEndingSoon_usesTheTrialTexts() {
        subscription(SubscriptionKind.TRIAL, END);

        remindersAt(END.minusDays(1)).remind(STORE);

        CreateNotificationCommand command = sent();
        assertEquals("Tu período de prueba termina pronto", command.title());
        assertEquals("Tu prueba vence el 10/12/2026. Solicita un plan en Mi plan para seguir operando.", command.message());
    }

    @Test
    void paidEndingSoon_usesThePlanTexts() {
        subscription(SubscriptionKind.PAID, END);

        remindersAt(END.minusDays(1)).remind(STORE);

        CreateNotificationCommand command = sent();
        assertEquals("SUBSCRIPTION_ENDING_SOON", command.type());
        assertEquals("Tu plan vence pronto", command.title());
        assertEquals("Tu plan vence el 10/12/2026. Renuévalo en Mi plan.", command.message());
    }

    @Test
    void atTheEnd_sendsPastDueWithTheGraceDate() {
        StoreSubscription s = subscription(SubscriptionKind.PAID, END);

        assertEquals(ReminderState.PAST_DUE, remindersAt(END).remind(STORE));

        CreateNotificationCommand command = sent();
        assertEquals("SUBSCRIPTION_PAST_DUE", command.type());
        assertEquals("Tu plan venció", command.title());
        assertEquals("Tienes hasta el 13/12/2026 para renovarlo antes de que el local quede en solo lectura.", command.message());
        assertEquals("PAST_DUE", s.getLastNotifiedState());
    }

    @Test
    void whenTheGraceEnds_sendsReadOnly() {
        StoreSubscription s = subscription(SubscriptionKind.TRIAL, END);

        assertEquals(ReminderState.PAST_DUE, remindersAt(END.plusDays(3).minusSeconds(1)).remind(STORE));
        verify(notifications, times(1)).createNotification(any());

        assertEquals(ReminderState.READ_ONLY, remindersAt(END.plusDays(3)).remind(STORE));

        ArgumentCaptor<CreateNotificationCommand> captor = ArgumentCaptor.forClass(CreateNotificationCommand.class);
        verify(notifications, times(2)).createNotification(captor.capture());
        CreateNotificationCommand command = captor.getAllValues().get(1);
        assertEquals("SUBSCRIPTION_READ_ONLY", command.type());
        assertEquals("Tu local está en solo lectura", command.title());
        assertEquals("Puedes consultar tu información, pero no registrar operaciones. Renueva tu plan en Mi plan.",
                command.message());
        assertEquals("READ_ONLY", s.getLastNotifiedState());
    }

    @Test
    void secondRunWithNoChange_sendsNothing() {
        subscription(SubscriptionKind.PAID, END);
        SubscriptionReminders reminders = remindersAt(END.minusDays(1));

        assertEquals(ReminderState.ENDING_SOON, reminders.remind(STORE));
        assertNull(reminders.remind(STORE));

        verify(notifications, times(1)).createNotification(any());
    }

    @Test
    void storeFoundReadOnlyWithNoPriorReminder_getsOnlyTheReadOnlyOne() {
        subscription(SubscriptionKind.PAID, END);

        assertEquals(ReminderState.READ_ONLY, remindersAt(END.plusDays(10)).remind(STORE));

        assertEquals("SUBSCRIPTION_READ_ONLY", sent().type());
    }

    @Test
    void newPeriodWithColumnsReset_sendsAgain() {
        StoreSubscription s = subscription(SubscriptionKind.PAID, END);
        remindersAt(END.minusDays(1)).remind(STORE);
        // a plan approval renews the period and resets both columns
        LocalDateTime newEnd = END.plusMonths(1);
        s.setCurrentPeriodEnd(newEnd);
        s.setLastNotifiedState(null);
        s.setLastNotifiedPeriodEnd(null);

        assertEquals(ReminderState.ENDING_SOON, remindersAt(newEnd.minusDays(1)).remind(STORE));

        verify(notifications, times(2)).createNotification(any());
        assertEquals(newEnd, s.getLastNotifiedPeriodEnd());
    }

    @Test
    void sameStateButDifferentPeriodEnd_sendsAgain() {
        StoreSubscription s = subscription(SubscriptionKind.PAID, END);
        s.setLastNotifiedState("ENDING_SOON");
        s.setLastNotifiedPeriodEnd(END.minusMonths(1));

        assertEquals(ReminderState.ENDING_SOON, remindersAt(END.minusDays(1)).remind(STORE));
    }

    @Test
    void courtesyWithoutAnEnd_isNeverNotified() {
        StoreSubscription s = subscription(SubscriptionKind.COURTESY, null);

        assertNull(remindersAt(END.plusYears(5)).remind(STORE));

        verifyNoInteractions(notifications);
        assertNull(s.getLastNotifiedState());
    }

    @Test
    void farFromTheEnd_orWithoutASubscription_sendsNothing() {
        subscription(SubscriptionKind.PAID, END);
        assertNull(remindersAt(END.minusDays(20)).remind(STORE));

        when(subscriptions.findByIdForUpdate(STORE)).thenReturn(Optional.empty());
        assertNull(remindersAt(END).remind(STORE));

        verifyNoInteractions(notifications);
    }

    @Test
    void onlyTheTwoNotificationColumnsChange() {
        StoreSubscription s = subscription(SubscriptionKind.TRIAL, END);

        remindersAt(END.plusDays(1)).remind(STORE);

        assertEquals(SubscriptionKind.TRIAL, s.getKind());
        assertEquals(START, s.getCurrentPeriodStart());
        assertEquals(END, s.getCurrentPeriodEnd());
        assertEquals(START, s.getCreatedAt());
        assertEquals(START, s.getUpdatedAt());
        verify(subscriptions, never()).save(any());
    }

    @Test
    void whenTheNotificationFails_theColumnsAreNotRecordedAndTheErrorPropagates() {
        StoreSubscription s = subscription(SubscriptionKind.PAID, END);
        doThrow(new IllegalStateException("boom")).when(notifications).createNotification(any());

        assertThrows(IllegalStateException.class, () -> remindersAt(END.minusDays(1)).remind(STORE));

        assertNull(s.getLastNotifiedState());
        assertNull(s.getLastNotifiedPeriodEnd());
    }
}
