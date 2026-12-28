package com.sciencebot.pos.subscriptions.internal.services;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.stores.PlanDto;
import com.sciencebot.pos.stores.StoreDto;
import com.sciencebot.pos.notifications.NotificationFacade;
import com.sciencebot.pos.stores.StoreFacade;
import com.sciencebot.pos.subscriptions.BillingCycle;
import com.sciencebot.pos.subscriptions.PlanRequestStatus;
import com.sciencebot.pos.subscriptions.StoreSubscriptionDto;
import com.sciencebot.pos.subscriptions.SubscriptionKind;
import com.sciencebot.pos.subscriptions.SubscriptionStatus;
import com.sciencebot.pos.subscriptions.internal.entities.PlanRequest;
import com.sciencebot.pos.subscriptions.internal.entities.StoreSubscription;
import com.sciencebot.pos.subscriptions.internal.entities.SubscriptionEvent;
import com.sciencebot.pos.subscriptions.internal.entities.SubscriptionEventType;
import com.sciencebot.pos.subscriptions.internal.mappers.PlanRequestMapper;
import com.sciencebot.pos.subscriptions.internal.mappers.StoreSubscriptionMapper;
import com.sciencebot.pos.subscriptions.internal.repositories.PlanRequestRepository;
import com.sciencebot.pos.subscriptions.internal.repositories.StoreSubscriptionRepository;
import com.sciencebot.pos.subscriptions.internal.repositories.SubscriptionEventRepository;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SubscriptionServiceImplTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 9, 30, 0);
    private static final Long STORE = 7L;

    @Mock private StoreSubscriptionRepository subscriptions;
    @Mock private SubscriptionEventRepository events;
    @Mock private PlanRequestRepository planRequests;
    @Mock private StoreFacade storeFacade;
    @Mock private NotificationFacade notificationFacade;

    private SubscriptionServiceImpl service;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        SubscriptionPolicy policy = new SubscriptionPolicy(Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC), 8, 3);
        service = new SubscriptionServiceImpl(subscriptions, events, planRequests, policy,
                new StoreSubscriptionMapper(), new PlanRequestMapper(), storeFacade, notificationFacade,
                org.mockito.Mockito.mock(com.sciencebot.pos.payments.PaymentFacade.class),
                // 8 is a branch of 7: it runs on the plan of 7.
                storeId -> storeId != null && storeId == 8L ? STORE : storeId);
    }

    @AfterEach
    void clean() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
    }

    private static StoreSubscription row(SubscriptionKind kind, LocalDateTime end) {
        StoreSubscription s = new StoreSubscription();
        s.setStoreId(STORE);
        s.setKind(kind);
        s.setCurrentPeriodStart(NOW.minusDays(5));
        s.setCurrentPeriodEnd(end);
        return s;
    }

    private void storeExists() {
        when(storeFacade.getById(STORE)).thenReturn(new StoreDto(STORE, "Tienda Sol", null, null, null, "t@test.com",
                null, null, null, "ACTIVE", true, null, null, "BASIC", "RETAIL", "DEFAULT", List.of("RETAIL"), List.of()));
    }

    // --- branches inherit the main store's plan ---

    @Test
    void aBranchCannotStartAnOnlinePayment() {
        TenantContext.setStoreId(8L);

        assertThrows(org.springframework.security.access.AccessDeniedException.class,
                () -> service.startPlanRequestCheckout(1L));
        verify(planRequests, never()).findByIdAndStoreId(any(), any());
    }

    /** Throwing would roll the payment back on every webhook, leaving a charged customer without any record. */
    @Test
    void aPaymentOfAStoreThatBecameABranch_isRecordedAsUnapplied_withoutThrowing() {
        when(subscriptions.findByIdForUpdate(8L)).thenReturn(Optional.of(row(SubscriptionKind.PAID, NOW.plusDays(3))));

        service.approveByPayment(new com.sciencebot.pos.payments.PaymentApprovedEvent("PLAN-1-X", "PLAN_REQUEST", 1L, 8L,
                10000L, "TX-1"));

        var event = org.mockito.ArgumentCaptor.forClass(
                com.sciencebot.pos.subscriptions.internal.entities.SubscriptionEvent.class);
        verify(events).save(event.capture());
        assertEquals(com.sciencebot.pos.subscriptions.internal.entities.SubscriptionEventType.PAYMENT_UNAPPLIED,
                event.getValue().getEventType());
        assertEquals("wompi", event.getValue().getPerformedBy());
        verify(storeFacade, never()).changePlan(any(), any(), any());
    }

    @Test
    void aBranchReadsTheSubscriptionOfItsMainStore_andCannotAskForPlans() {
        storeExists();
        when(subscriptions.findById(STORE)).thenReturn(Optional.of(row(SubscriptionKind.PAID, NOW.minusDays(30))));

        assertTrue(service.isReadOnly(8L));
        assertEquals("BASIC", service.findForStore(8L).orElseThrow().planCode());

        TenantContext.setStoreId(8L);
        assertThrows(org.springframework.security.access.AccessDeniedException.class, () -> service.cancelRequest(1L));
    }

    // --- startTrial ---

    @Test
    void startTrial_createsATrialOfEightDaysFromNow_andRecordsTheEvent() {
        when(subscriptions.existsById(STORE)).thenReturn(false);

        service.startTrial(STORE);

        ArgumentCaptor<StoreSubscription> saved = ArgumentCaptor.forClass(StoreSubscription.class);
        verify(subscriptions).save(saved.capture());
        assertEquals(STORE, saved.getValue().getStoreId());
        assertEquals(SubscriptionKind.TRIAL, saved.getValue().getKind());
        assertEquals(NOW, saved.getValue().getCurrentPeriodStart());
        assertEquals(NOW.plusDays(8), saved.getValue().getCurrentPeriodEnd());
        assertEquals(NOW, saved.getValue().getCreatedAt());
        assertEquals(NOW, saved.getValue().getUpdatedAt());

        ArgumentCaptor<SubscriptionEvent> event = ArgumentCaptor.forClass(SubscriptionEvent.class);
        verify(events).save(event.capture());
        assertEquals(STORE, event.getValue().getStoreId());
        assertEquals(SubscriptionEventType.TRIAL_STARTED, event.getValue().getEventType());
        assertEquals("system", event.getValue().getPerformedBy());
        assertEquals(NOW, event.getValue().getCreatedAt());
        assertTrue(event.getValue().getDetail().contains("8"));
    }

    /** A clock that moves forward 1 microsecond on every read, like a nanosecond-resolution system clock. */
    private static final class TickingClock extends Clock {
        private Instant current = NOW.toInstant(ZoneOffset.UTC);

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() {
            Instant read = current;
            current = current.plus(1, ChronoUnit.MICROS);
            return read;
        }
    }

    @Test
    void startTrial_lastsExactlyTheConfiguredDays_evenIfTheClockAdvancesBetweenReads() {
        SubscriptionPolicy ticking = new SubscriptionPolicy(new TickingClock(), 8, 3);
        service = new SubscriptionServiceImpl(subscriptions, events, planRequests, ticking,
                new StoreSubscriptionMapper(), new PlanRequestMapper(), storeFacade, notificationFacade,
                org.mockito.Mockito.mock(com.sciencebot.pos.payments.PaymentFacade.class),
                // 8 is a branch of 7: it runs on the plan of 7.
                storeId -> storeId != null && storeId == 8L ? STORE : storeId);
        when(subscriptions.existsById(STORE)).thenReturn(false);

        service.startTrial(STORE);

        ArgumentCaptor<StoreSubscription> saved = ArgumentCaptor.forClass(StoreSubscription.class);
        verify(subscriptions).save(saved.capture());
        assertEquals(Duration.ofDays(8),
                Duration.between(saved.getValue().getCurrentPeriodStart(), saved.getValue().getCurrentPeriodEnd()));
    }

    @Test
    void startTrial_recordsTheAuthenticatedUserAsActor() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("root", null));
        when(subscriptions.existsById(STORE)).thenReturn(false);

        service.startTrial(STORE);

        ArgumentCaptor<SubscriptionEvent> event = ArgumentCaptor.forClass(SubscriptionEvent.class);
        verify(events).save(event.capture());
        assertEquals("root", event.getValue().getPerformedBy());
    }

    @Test
    void startTrial_isANoOpWhenTheStoreAlreadyHasASubscription() {
        when(subscriptions.existsById(STORE)).thenReturn(true);

        service.startTrial(STORE);

        verify(subscriptions, never()).save(any());
        verify(events, never()).save(any());
    }

    // --- reads ---

    @Test
    void findForStore_returnsTheEffectiveStatusWithTheCurrentPlanAndNoPendingRequest() {
        when(subscriptions.findById(STORE)).thenReturn(Optional.of(row(SubscriptionKind.PAID, NOW.plusDays(10))));
        when(planRequests.findFirstByStoreIdAndStatus(STORE, PlanRequestStatus.PENDING)).thenReturn(Optional.empty());
        storeExists();

        StoreSubscriptionDto dto = service.findForStore(STORE).orElseThrow();

        assertEquals(STORE, dto.storeId());
        assertEquals(SubscriptionStatus.ACTIVE, dto.status());
        assertEquals(SubscriptionKind.PAID, dto.kind());
        assertEquals("BASIC", dto.planCode());
        assertEquals(NOW.minusDays(5), dto.currentPeriodStart());
        assertEquals(NOW.plusDays(10), dto.currentPeriodEnd());
        assertEquals(NOW.plusDays(13), dto.graceEndsAt());
        assertNull(dto.pendingRequest());
    }

    @Test
    void findForStore_trialInsideItsPeriodIsTrialing_andPastDueAfterTheEnd() {
        when(subscriptions.findById(STORE)).thenReturn(Optional.of(row(SubscriptionKind.TRIAL, NOW.plusDays(2))));
        storeExists();
        assertEquals(SubscriptionStatus.TRIALING, service.findForStore(STORE).orElseThrow().status());

        when(subscriptions.findById(STORE)).thenReturn(Optional.of(row(SubscriptionKind.TRIAL, NOW.minusDays(1))));
        assertEquals(SubscriptionStatus.PAST_DUE, service.findForStore(STORE).orElseThrow().status());
    }

    @Test
    void findForStore_courtesyWithoutEndHasNoEndNorGraceEnd() {
        when(subscriptions.findById(STORE)).thenReturn(Optional.of(row(SubscriptionKind.COURTESY, null)));
        storeExists();

        StoreSubscriptionDto dto = service.findForStore(STORE).orElseThrow();

        assertEquals(SubscriptionStatus.ACTIVE, dto.status());
        assertEquals(SubscriptionKind.COURTESY, dto.kind());
        assertNull(dto.currentPeriodEnd());
        assertNull(dto.graceEndsAt());
    }

    @Test
    void findForStore_fillsThePendingRequestWithTheStoreAndPlanNames() {
        when(subscriptions.findById(STORE)).thenReturn(Optional.of(row(SubscriptionKind.TRIAL, NOW.plusDays(2))));
        PlanRequest pending = new PlanRequest();
        pending.setId(11L);
        pending.setStoreId(STORE);
        pending.setPlanCode("PRO");
        pending.setBillingCycle(BillingCycle.YEARLY);
        pending.setAmount(new BigDecimal("990000.00"));
        pending.setStatus(PlanRequestStatus.PENDING);
        pending.setRequestedBy("dueno");
        pending.setCreatedAt(NOW.minusHours(1));
        when(planRequests.findFirstByStoreIdAndStatus(STORE, PlanRequestStatus.PENDING)).thenReturn(Optional.of(pending));
        storeExists();
        when(storeFacade.listPlans()).thenReturn(List.of(
                new PlanDto("BASIC", "Basico", 1, 2, null, null, null, false, List.of()),
                new PlanDto("PRO", "Profesional", 4, 5, new BigDecimal("99000"), new BigDecimal("990000"), null, false, List.of())));

        var request = service.findForStore(STORE).orElseThrow().pendingRequest();

        assertEquals(11L, request.id());
        assertEquals(STORE, request.storeId());
        assertEquals("Tienda Sol", request.storeName());
        assertEquals("PRO", request.planCode());
        assertEquals("Profesional", request.planName());
        assertEquals(BillingCycle.YEARLY, request.billingCycle());
        assertEquals(new BigDecimal("990000.00"), request.amount());
        assertEquals(PlanRequestStatus.PENDING, request.status());
        assertEquals("dueno", request.requestedBy());
        assertEquals(NOW.minusHours(1), request.createdAt());
        assertNull(request.reviewedBy());
    }

    @Test
    void findForStore_withoutARowIsEmpty() {
        when(subscriptions.findById(STORE)).thenReturn(Optional.empty());

        assertTrue(service.findForStore(STORE).isEmpty());
        assertTrue(service.findForStore(null).isEmpty());
    }

    @Test
    void getMine_usesTheStoreInContext() {
        TenantContext.setStoreId(STORE);
        when(subscriptions.findById(STORE)).thenReturn(Optional.of(row(SubscriptionKind.TRIAL, NOW.plusDays(2))));
        storeExists();

        assertEquals(SubscriptionStatus.TRIALING, service.getMine().status());
    }

    @Test
    void getMine_withoutAStoreInContextOrWithoutASubscription_isNotFound() {
        assertThrows(EntityNotFoundException.class, () -> service.getMine());

        TenantContext.setStoreId(STORE);
        when(subscriptions.findById(STORE)).thenReturn(Optional.empty());
        assertThrows(EntityNotFoundException.class, () -> service.getMine());
    }

    // --- isReadOnly ---

    @Test
    void isReadOnly_isTrueOnlyWhenTheGraceHasEnded() {
        when(subscriptions.findById(STORE)).thenReturn(Optional.of(row(SubscriptionKind.PAID, NOW.minusDays(3))));
        assertTrue(service.isReadOnly(STORE));

        when(subscriptions.findById(STORE)).thenReturn(Optional.of(row(SubscriptionKind.PAID, NOW.minusDays(3).plusSeconds(1))));
        assertFalse(service.isReadOnly(STORE), "still inside the grace");

        when(subscriptions.findById(STORE)).thenReturn(Optional.of(row(SubscriptionKind.PAID, NOW.minusHours(1))));
        assertFalse(service.isReadOnly(STORE), "past due is not read only");

        when(subscriptions.findById(STORE)).thenReturn(Optional.of(row(SubscriptionKind.COURTESY, null)));
        assertFalse(service.isReadOnly(STORE));
    }

    @Test
    void isReadOnly_aStoreWithoutARowIsNotRestricted_andOnlyReadsTheSubscriptionRow() {
        when(subscriptions.findById(STORE)).thenReturn(Optional.empty());

        assertFalse(service.isReadOnly(STORE));
        assertFalse(service.isReadOnly(null));
        verify(subscriptions).findById(STORE);
        org.mockito.Mockito.verifyNoInteractions(storeFacade, planRequests, events);
    }
}
