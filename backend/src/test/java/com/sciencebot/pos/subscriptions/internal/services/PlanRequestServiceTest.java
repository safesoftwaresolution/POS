package com.sciencebot.pos.subscriptions.internal.services;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.notifications.CreateNotificationCommand;
import com.sciencebot.pos.notifications.NotificationFacade;
import com.sciencebot.pos.stores.PlanDto;
import com.sciencebot.pos.stores.StoreDto;
import com.sciencebot.pos.stores.StoreFacade;
import com.sciencebot.pos.subscriptions.ApprovePlanRequestCommand;
import com.sciencebot.pos.subscriptions.BillingCycle;
import com.sciencebot.pos.subscriptions.CreatePlanRequestCommand;
import com.sciencebot.pos.subscriptions.PlanRequestDto;
import com.sciencebot.pos.subscriptions.PlanPaymentChannel;
import com.sciencebot.pos.subscriptions.PlanRequestStatus;
import com.sciencebot.pos.subscriptions.ReferenceMatchDto;
import com.sciencebot.pos.subscriptions.RejectPlanRequestCommand;
import com.sciencebot.pos.subscriptions.SetSubscriptionPeriodCommand;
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
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PlanRequestServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 9, 30, 0);
    private static final Long STORE = 7L;
    private static final Long REQUEST = 41L;

    @Mock private StoreSubscriptionRepository subscriptions;
    @Mock private SubscriptionEventRepository events;
    @Mock private PlanRequestRepository planRequests;
    @Mock private StoreFacade storeFacade;
    @Mock private NotificationFacade notificationFacade;

    private SubscriptionServiceImpl service;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        useClockAt(NOW);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("actor", null));
        when(storeFacade.listPlans()).thenReturn(List.of(
                new PlanDto("BASIC", "Básico", 1, 2, new BigDecimal("30000"), null, null, false, List.of()),
                new PlanDto("PRO", "Pro", 4, 5, new BigDecimal("50000.00"), new BigDecimal("500000.00"), null, false, List.of())));
        when(storeFacade.getById(STORE)).thenReturn(new StoreDto(STORE, "Tienda Sol", null, null, null, "t@test.com",
                null, null, null, "ACTIVE", true, null, null, "BASIC", "RETAIL", "DEFAULT", List.of("RETAIL"), List.of()));
        when(planRequests.save(any(PlanRequest.class))).thenAnswer(i -> i.getArgument(0));
        when(subscriptions.save(any(StoreSubscription.class))).thenAnswer(i -> i.getArgument(0));
    }

    @AfterEach
    void clean() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
    }

    private void useClockAt(LocalDateTime now) {
        SubscriptionPolicy policy = new SubscriptionPolicy(Clock.fixed(now.toInstant(ZoneOffset.UTC), ZoneOffset.UTC), 8, 3);
        service = new SubscriptionServiceImpl(subscriptions, events, planRequests, policy,
                new StoreSubscriptionMapper(), new PlanRequestMapper(), storeFacade, notificationFacade,
                org.mockito.Mockito.mock(com.sciencebot.pos.payments.PaymentFacade.class), storeId -> storeId);
    }

    private StoreSubscription subscription(SubscriptionKind kind, LocalDateTime end) {
        StoreSubscription s = new StoreSubscription();
        s.setStoreId(STORE);
        s.setKind(kind);
        s.setCurrentPeriodStart(NOW.minusDays(20));
        s.setCurrentPeriodEnd(end);
        s.setLastNotifiedState("PAST_DUE");
        s.setLastNotifiedPeriodEnd(NOW.minusDays(1));
        return s;
    }

    private void storeHasSubscription(SubscriptionKind kind, LocalDateTime end) {
        when(subscriptions.findByIdForUpdate(STORE)).thenReturn(Optional.of(subscription(kind, end)));
    }

    private PlanRequest pending(BillingCycle cycle) {
        PlanRequest r = new PlanRequest();
        r.setId(REQUEST);
        r.setStoreId(STORE);
        r.setPlanCode("PRO");
        r.setBillingCycle(cycle);
        r.setAmount(new BigDecimal("50000.00"));
        r.setStatus(PlanRequestStatus.PENDING);
        r.setRequestedBy("dueno");
        r.setCreatedAt(NOW.minusDays(1));
        return r;
    }

    private PlanRequest pendingRequestLoaded(BillingCycle cycle) {
        PlanRequest r = pending(cycle);
        when(planRequests.findStoreIdById(REQUEST)).thenReturn(Optional.of(STORE));
        when(planRequests.findById(REQUEST)).thenReturn(Optional.of(r));
        return r;
    }

    private SubscriptionEvent savedEvent() {
        ArgumentCaptor<SubscriptionEvent> captor = ArgumentCaptor.forClass(SubscriptionEvent.class);
        verify(events).save(captor.capture());
        return captor.getValue();
    }

    // --- requestPlan ---

    @Test
    void requestPlan_createsAPendingRequestWithThePriceOfTheCycleAndRecordsTheEvent() {
        TenantContext.setStoreId(STORE);
        storeHasSubscription(SubscriptionKind.TRIAL, NOW.plusDays(3));

        PlanRequestDto dto = service.requestPlan(new CreatePlanRequestCommand("pro", BillingCycle.YEARLY));

        ArgumentCaptor<PlanRequest> saved = ArgumentCaptor.forClass(PlanRequest.class);
        verify(planRequests).save(saved.capture());
        assertEquals(STORE, saved.getValue().getStoreId());
        assertEquals("PRO", saved.getValue().getPlanCode());
        assertEquals(BillingCycle.YEARLY, saved.getValue().getBillingCycle());
        assertEquals(new BigDecimal("500000.00"), saved.getValue().getAmount());
        assertEquals(PlanRequestStatus.PENDING, saved.getValue().getStatus());
        assertEquals("actor", saved.getValue().getRequestedBy());
        assertEquals(NOW, saved.getValue().getCreatedAt());
        assertEquals(PlanRequestStatus.PENDING, dto.status());
        assertEquals("Tienda Sol", dto.storeName());
        assertEquals("Pro", dto.planName());

        SubscriptionEvent event = savedEvent();
        assertEquals(SubscriptionEventType.PLAN_REQUESTED, event.getEventType());
        assertEquals(STORE, event.getStoreId());
        assertEquals("actor", event.getPerformedBy());
        assertEquals(NOW, event.getCreatedAt());
        assertTrue(event.getDetail().contains("PRO") && event.getDetail().contains("YEARLY"));
    }

    @Test
    void requestPlan_takesTheStoreLockBeforeReadingAnythingElse() {
        TenantContext.setStoreId(STORE);
        storeHasSubscription(SubscriptionKind.TRIAL, NOW.plusDays(3));

        service.requestPlan(new CreatePlanRequestCommand("PRO", BillingCycle.MONTHLY));

        InOrder order = inOrder(subscriptions, planRequests);
        order.verify(subscriptions).findByIdForUpdate(STORE);
        order.verify(planRequests).findFirstByStoreIdAndStatus(STORE, PlanRequestStatus.PENDING);
    }

    @Test
    void requestPlan_withoutAPriceForTheCycle_is400() {
        TenantContext.setStoreId(STORE);
        storeHasSubscription(SubscriptionKind.TRIAL, NOW.plusDays(3));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.requestPlan(new CreatePlanRequestCommand("BASIC", BillingCycle.YEARLY)));

        assertEquals("Este plan aún no tiene precio para ese período", ex.getMessage());
        verify(planRequests, never()).save(any());
    }

    @Test
    void requestPlan_withAnUnknownPlan_is400() {
        TenantContext.setStoreId(STORE);
        storeHasSubscription(SubscriptionKind.TRIAL, NOW.plusDays(3));

        assertThrows(IllegalArgumentException.class,
                () -> service.requestPlan(new CreatePlanRequestCommand("NOPE", BillingCycle.MONTHLY)));
        verify(planRequests, never()).save(any());
    }

    @Test
    void requestPlan_whenThereIsAPendingOne_isAConflict() {
        TenantContext.setStoreId(STORE);
        storeHasSubscription(SubscriptionKind.TRIAL, NOW.plusDays(3));
        when(planRequests.findFirstByStoreIdAndStatus(STORE, PlanRequestStatus.PENDING))
                .thenReturn(Optional.of(pending(BillingCycle.MONTHLY)));

        assertThrows(IllegalStateException.class,
                () -> service.requestPlan(new CreatePlanRequestCommand("PRO", BillingCycle.MONTHLY)));
        verify(planRequests, never()).save(any());
    }

    @Test
    void requestPlan_withoutSubscriptionOrStore_is404() {
        TenantContext.setStoreId(STORE);
        when(subscriptions.findByIdForUpdate(STORE)).thenReturn(Optional.empty());
        assertThrows(EntityNotFoundException.class,
                () -> service.requestPlan(new CreatePlanRequestCommand("PRO", BillingCycle.MONTHLY)));

        TenantContext.clear();
        assertThrows(EntityNotFoundException.class,
                () -> service.requestPlan(new CreatePlanRequestCommand("PRO", BillingCycle.MONTHLY)));
    }

    // --- cancelRequest ---

    @Test
    void cancelRequest_marksItCanceledWithReviewerAndRecordsTheEvent() {
        TenantContext.setStoreId(STORE);
        storeHasSubscription(SubscriptionKind.PAID, NOW.plusDays(3));
        PlanRequest request = pending(BillingCycle.MONTHLY);
        when(planRequests.findByIdAndStoreId(REQUEST, STORE)).thenReturn(Optional.of(request));

        service.cancelRequest(REQUEST);

        assertEquals(PlanRequestStatus.CANCELED, request.getStatus());
        assertEquals("actor", request.getReviewedBy());
        assertEquals(NOW, request.getReviewedAt());
        SubscriptionEvent event = savedEvent();
        assertEquals(SubscriptionEventType.REQUEST_CANCELED, event.getEventType());
        assertEquals(NOW, event.getCreatedAt());
    }

    @Test
    void cancelRequest_ofAnotherStoreOrUnknown_is404() {
        TenantContext.setStoreId(STORE);
        storeHasSubscription(SubscriptionKind.PAID, NOW.plusDays(3));
        when(planRequests.findByIdAndStoreId(REQUEST, STORE)).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () -> service.cancelRequest(REQUEST));
        verify(events, never()).save(any());
    }

    @Test
    void cancelRequest_notPending_isAConflict() {
        TenantContext.setStoreId(STORE);
        storeHasSubscription(SubscriptionKind.PAID, NOW.plusDays(3));
        PlanRequest request = pending(BillingCycle.MONTHLY);
        request.setStatus(PlanRequestStatus.APPROVED);
        when(planRequests.findByIdAndStoreId(REQUEST, STORE)).thenReturn(Optional.of(request));

        assertThrows(IllegalStateException.class, () -> service.cancelRequest(REQUEST));
        assertEquals(PlanRequestStatus.APPROVED, request.getStatus());
    }

    // --- listRequests ---

    @Test
    void listRequests_filtersByStatusAndAllListsEveryStatus() {
        Pageable pageable = PageRequest.of(0, 20);
        PlanRequest request = pending(BillingCycle.MONTHLY);
        when(planRequests.findByStatusInAndPaymentChannelIn(any(), any(), any())).thenReturn(new PageImpl<>(List.of(request)));

        Page<PlanRequestDto> pending = service.listRequests(PlanRequestStatus.PENDING, PlanPaymentChannel.SUPPORT, pageable);
        assertEquals("Tienda Sol", pending.getContent().get(0).storeName());
        verify(planRequests).findByStatusInAndPaymentChannelIn(eq(Set.of(PlanRequestStatus.PENDING)),
                eq(Set.of(PlanPaymentChannel.SUPPORT)), any());

        service.listRequests(null, null, pageable);
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(planRequests).findByStatusInAndPaymentChannelIn(eq(Set.of(PlanRequestStatus.values())),
                eq(Set.of(PlanPaymentChannel.values())), captor.capture());
        assertEquals("createdAt: DESC,id: DESC", captor.getValue().getSort().toString());
    }

    // --- approveRequest ---

    private void approve(BillingCycle cycle, StoreSubscription current) {
        when(subscriptions.findByIdForUpdate(STORE)).thenReturn(Optional.of(current));
        pendingRequestLoaded(cycle);
        service.approveRequest(REQUEST, new ApprovePlanRequestCommand("  REF-1 "));
    }

    @Test
    void approve_expiredPeriod_startsNowAndAddsOneMonth() {
        StoreSubscription current = subscription(SubscriptionKind.PAID, NOW.minusDays(2));
        approve(BillingCycle.MONTHLY, current);

        assertEquals(SubscriptionKind.PAID, current.getKind());
        assertEquals(NOW, current.getCurrentPeriodStart());
        assertEquals(NOW.plusMonths(1), current.getCurrentPeriodEnd());
        assertEquals(NOW, current.getUpdatedAt());
    }

    @Test
    void approve_periodStillRunning_startsAtTheOldEnd() {
        LocalDateTime oldEnd = NOW.plusDays(5);
        StoreSubscription current = subscription(SubscriptionKind.PAID, oldEnd);
        approve(BillingCycle.MONTHLY, current);

        assertEquals(oldEnd, current.getCurrentPeriodStart());
        assertEquals(oldEnd.plusMonths(1), current.getCurrentPeriodEnd());
    }

    @Test
    void approve_trialStillRunning_startsAtTheTrialEnd() {
        LocalDateTime trialEnd = NOW.plusDays(2);
        StoreSubscription current = subscription(SubscriptionKind.TRIAL, trialEnd);
        approve(BillingCycle.YEARLY, current);

        assertEquals(SubscriptionKind.PAID, current.getKind());
        assertEquals(trialEnd, current.getCurrentPeriodStart());
        assertEquals(trialEnd.plusYears(1), current.getCurrentPeriodEnd());
    }

    @Test
    void approve_courtesyWithoutEnd_startsNow() {
        StoreSubscription current = subscription(SubscriptionKind.COURTESY, null);
        approve(BillingCycle.MONTHLY, current);

        assertEquals(SubscriptionKind.PAID, current.getKind());
        assertEquals(NOW, current.getCurrentPeriodStart());
        assertEquals(NOW.plusMonths(1), current.getCurrentPeriodEnd());
    }

    @Test
    void approve_monthly_acrossAMonthEnd_clampsToTheLastDay() {
        LocalDateTime jan31 = LocalDateTime.of(2027, 1, 31, 23, 59, 59);
        StoreSubscription current = subscription(SubscriptionKind.PAID, jan31);
        approve(BillingCycle.MONTHLY, current);

        assertEquals(LocalDateTime.of(2027, 2, 28, 23, 59, 59), current.getCurrentPeriodEnd());
    }

    @Test
    void approve_yearly_acrossFeb29_clampsToFeb28() {
        LocalDateTime feb29 = LocalDateTime.of(2028, 2, 29, 12, 0, 0);
        useClockAt(LocalDateTime.of(2028, 2, 1, 8, 0, 0));
        StoreSubscription current = subscription(SubscriptionKind.PAID, feb29);
        approve(BillingCycle.YEARLY, current);

        assertEquals(feb29, current.getCurrentPeriodStart());
        assertEquals(LocalDateTime.of(2029, 2, 28, 12, 0, 0), current.getCurrentPeriodEnd());
    }

    @Test
    void approve_changesThePlan_resetsNotificationState_marksTheRequest_writesEventAndNotifies() {
        StoreSubscription current = subscription(SubscriptionKind.PAID, NOW.minusDays(1));
        when(subscriptions.findByIdForUpdate(STORE)).thenReturn(Optional.of(current));
        PlanRequest request = pendingRequestLoaded(BillingCycle.MONTHLY);

        PlanRequestDto dto = service.approveRequest(REQUEST, new ApprovePlanRequestCommand("  REF-1 "));

        verify(storeFacade).changePlan(STORE, "PRO");
        assertNull(current.getLastNotifiedState());
        assertNull(current.getLastNotifiedPeriodEnd());
        assertEquals(PlanRequestStatus.APPROVED, request.getStatus());
        assertEquals("actor", request.getReviewedBy());
        assertEquals(NOW, request.getReviewedAt());
        assertEquals("REF-1", request.getPaymentReference());
        assertEquals(PlanRequestStatus.APPROVED, dto.status());

        SubscriptionEvent event = savedEvent();
        assertEquals(SubscriptionEventType.REQUEST_APPROVED, event.getEventType());
        assertEquals(NOW, event.getCreatedAt());
        String detail = event.getDetail();
        assertTrue(detail.contains("PRO") && detail.contains("MONTHLY") && detail.contains("50000.00")
                && detail.contains("REF-1") && detail.contains(NOW.plusMonths(1).toString()), detail);

        ArgumentCaptor<CreateNotificationCommand> note = ArgumentCaptor.forClass(CreateNotificationCommand.class);
        verify(notificationFacade).createNotification(note.capture());
        assertEquals(STORE, note.getValue().storeId());
        assertEquals("PLAN_REQUEST_APPROVED", note.getValue().type());
        assertEquals("/plan", note.getValue().linkPath());
        assertTrue(note.getValue().message().contains("Pro"));
        assertTrue(note.getValue().message().contains("hasta el 01/01/2027."), note.getValue().message());
        assertFalse(note.getValue().message().contains("2027-01-01"), "the date is day/month/year, not ISO");

        InOrder order = inOrder(subscriptions, planRequests);
        order.verify(planRequests).findStoreIdById(REQUEST);
        order.verify(subscriptions).findByIdForUpdate(STORE);
        order.verify(planRequests).findById(REQUEST);
    }

    @Test
    void approve_notPending_isAConflictAndChangesNothing() {
        StoreSubscription current = subscription(SubscriptionKind.PAID, NOW.plusDays(2));
        when(subscriptions.findByIdForUpdate(STORE)).thenReturn(Optional.of(current));
        PlanRequest request = pendingRequestLoaded(BillingCycle.MONTHLY);
        request.setStatus(PlanRequestStatus.REJECTED);

        assertThrows(IllegalStateException.class,
                () -> service.approveRequest(REQUEST, new ApprovePlanRequestCommand("R")));

        verify(storeFacade, never()).changePlan(any(), any());
        verify(notificationFacade, never()).createNotification(any());
        verify(events, never()).save(any());
        assertEquals(NOW.plusDays(2), current.getCurrentPeriodEnd());
    }

    @Test
    void approve_unknownRequest_is404_andBlankReferenceIs400() {
        when(planRequests.findStoreIdById(REQUEST)).thenReturn(Optional.empty());
        assertThrows(EntityNotFoundException.class,
                () -> service.approveRequest(REQUEST, new ApprovePlanRequestCommand("R")));
        assertThrows(IllegalArgumentException.class,
                () -> service.approveRequest(REQUEST, new ApprovePlanRequestCommand("  ")));
    }

    // --- repeated payment reference (warning, never a block) ---

    private PlanRequest approvedElsewhere(Long id, Long storeId, String planCode, BillingCycle cycle, LocalDateTime at) {
        PlanRequest r = pending(cycle);
        r.setId(id);
        r.setStoreId(storeId);
        r.setPlanCode(planCode);
        r.setStatus(PlanRequestStatus.APPROVED);
        r.setReviewedAt(at);
        r.setPaymentReference("ref-1");
        return r;
    }

    @Test
    void approve_withARepeatedReference_stillApprovesEverything_andMarksTheEventWithTheCount() {
        StoreSubscription current = subscription(SubscriptionKind.PAID, NOW.plusDays(5));
        when(subscriptions.findByIdForUpdate(STORE)).thenReturn(Optional.of(current));
        PlanRequest request = pendingRequestLoaded(BillingCycle.MONTHLY);
        when(planRequests.countApprovedByReference("REF-1")).thenReturn(3L);

        PlanRequestDto dto = service.approveRequest(REQUEST, new ApprovePlanRequestCommand("  REF-1 "));

        assertEquals(PlanRequestStatus.APPROVED, dto.status());
        assertEquals(PlanRequestStatus.APPROVED, request.getStatus());
        assertEquals("REF-1", request.getPaymentReference());
        assertEquals(NOW.plusDays(5), current.getCurrentPeriodStart());
        assertEquals(NOW.plusDays(5).plusMonths(1), current.getCurrentPeriodEnd());
        verify(storeFacade).changePlan(STORE, "PRO");
        verify(notificationFacade).createNotification(any(CreateNotificationCommand.class));
        String detail = savedEvent().getDetail();
        assertTrue(detail.endsWith("referencia REF-1 | referencia repetida (3)"), detail);
        assertTrue(detail.length() <= 500);
    }

    @Test
    void approve_withAFirstTimeReference_writesTheEventWithoutMarker() {
        StoreSubscription current = subscription(SubscriptionKind.PAID, NOW.plusDays(5));
        when(subscriptions.findByIdForUpdate(STORE)).thenReturn(Optional.of(current));
        pendingRequestLoaded(BillingCycle.MONTHLY);
        when(planRequests.countApprovedByReference("REF-1")).thenReturn(0L);

        service.approveRequest(REQUEST, new ApprovePlanRequestCommand("  REF-1 "));

        String detail = savedEvent().getDetail();
        assertFalse(detail.contains("repetida"), detail);
        assertTrue(detail.endsWith("referencia REF-1"), detail);
    }

    @Test
    void approve_looksForRepeatedReferencesOnlyAfterTakingTheStoreLock() {
        storeHasSubscription(SubscriptionKind.PAID, NOW.plusDays(5));
        pendingRequestLoaded(BillingCycle.MONTHLY);

        service.approveRequest(REQUEST, new ApprovePlanRequestCommand("REF-1"));

        InOrder order = inOrder(planRequests, subscriptions);
        order.verify(planRequests).findStoreIdById(REQUEST);
        order.verify(subscriptions).findByIdForUpdate(STORE);
        order.verify(planRequests).findById(REQUEST);
        order.verify(planRequests).countApprovedByReference("REF-1");
    }

    @Test
    void listReferenceMatches_trimsTheReference_capsAtTen_andResolvesStoreAndPlanNames() {
        when(storeFacade.getById(8L)).thenReturn(new StoreDto(8L, "Tienda Luna", null, null, null, "l@test.com",
                null, null, null, "ACTIVE", true, null, null, "BASIC", "RETAIL", "DEFAULT", List.of("RETAIL"), List.of()));
        LocalDateTime second = NOW.minusDays(3);
        when(planRequests.findApprovedByReference(any(), any(Pageable.class))).thenReturn(List.of(
                approvedElsewhere(5L, STORE, "PRO", BillingCycle.YEARLY, NOW.minusDays(1)),
                approvedElsewhere(4L, 8L, "GONE", BillingCycle.MONTHLY, second)));

        List<ReferenceMatchDto> matches = service.listReferenceMatches("  Ref-1 ");

        ArgumentCaptor<Pageable> page = ArgumentCaptor.forClass(Pageable.class);
        verify(planRequests).findApprovedByReference(org.mockito.ArgumentMatchers.eq("Ref-1"), page.capture());
        assertEquals(0, page.getValue().getPageNumber());
        assertEquals(10, page.getValue().getPageSize());
        assertEquals(List.of(
                new ReferenceMatchDto(5L, STORE, "Tienda Sol", "PRO", "Pro", BillingCycle.YEARLY, NOW.minusDays(1)),
                new ReferenceMatchDto(4L, 8L, "Tienda Luna", "GONE", "GONE", BillingCycle.MONTHLY, second)), matches);
    }

    @Test
    void listReferenceMatches_withoutAMatch_isAnEmptyList() {
        when(planRequests.findApprovedByReference(any(), any(Pageable.class))).thenReturn(List.of());

        assertEquals(List.of(), service.listReferenceMatches("nadie"));
    }

    @Test
    void listReferenceMatches_withABlankOrNullReference_is400AndNeverQueries() {
        for (String blank : new String[]{null, "", "   "}) {
            assertThrows(IllegalArgumentException.class, () -> service.listReferenceMatches(blank));
        }
        verify(planRequests, never()).findApprovedByReference(any(), any());
    }

    // --- rejectRequest ---

    @Test
    void reject_marksItRejected_writesEventAndNotifiesWithTheReason() {
        StoreSubscription current = subscription(SubscriptionKind.PAID, NOW.plusDays(2));
        when(subscriptions.findByIdForUpdate(STORE)).thenReturn(Optional.of(current));
        PlanRequest request = pendingRequestLoaded(BillingCycle.MONTHLY);

        PlanRequestDto dto = service.rejectRequest(REQUEST, new RejectPlanRequestCommand(" Pago no recibido "));

        assertEquals(PlanRequestStatus.REJECTED, request.getStatus());
        assertEquals("Pago no recibido", request.getRejectionReason());
        assertEquals("actor", request.getReviewedBy());
        assertEquals(NOW, request.getReviewedAt());
        assertEquals(PlanRequestStatus.REJECTED, dto.status());
        verify(storeFacade, never()).changePlan(any(), any());
        assertEquals(NOW.plusDays(2), current.getCurrentPeriodEnd());

        SubscriptionEvent event = savedEvent();
        assertEquals(SubscriptionEventType.REQUEST_REJECTED, event.getEventType());
        assertTrue(event.getDetail().contains("Pago no recibido"));

        ArgumentCaptor<CreateNotificationCommand> note = ArgumentCaptor.forClass(CreateNotificationCommand.class);
        verify(notificationFacade).createNotification(note.capture());
        assertEquals("PLAN_REQUEST_REJECTED", note.getValue().type());
        assertEquals("/plan", note.getValue().linkPath());
        assertTrue(note.getValue().message().contains("Pago no recibido"));
    }

    @Test
    void reject_notPending_isAConflict_andBlankReasonIs400() {
        when(subscriptions.findByIdForUpdate(STORE)).thenReturn(Optional.of(subscription(SubscriptionKind.PAID, NOW)));
        PlanRequest request = pendingRequestLoaded(BillingCycle.MONTHLY);
        request.setStatus(PlanRequestStatus.CANCELED);

        assertThrows(IllegalStateException.class, () -> service.rejectRequest(REQUEST, new RejectPlanRequestCommand("x")));
        assertThrows(IllegalArgumentException.class, () -> service.rejectRequest(REQUEST, new RejectPlanRequestCommand(" ")));
        verify(notificationFacade, never()).createNotification(any());
    }

    // --- setPeriod ---

    @Test
    void setPeriod_withADate_isPaidUntilTheEndOfThatDay_andKeepsThePlan() {
        StoreSubscription current = subscription(SubscriptionKind.COURTESY, null);
        when(subscriptions.findByIdForUpdate(STORE)).thenReturn(Optional.of(current));

        StoreSubscriptionDto dto = service.setPeriod(STORE,
                new SetSubscriptionPeriodCommand(LocalDate.of(2027, 1, 31), " Acuerdo comercial "));

        assertEquals(SubscriptionKind.PAID, current.getKind());
        assertEquals(NOW, current.getCurrentPeriodStart());
        assertEquals(LocalDateTime.of(2027, 1, 31, 23, 59, 59), current.getCurrentPeriodEnd());
        assertNull(current.getLastNotifiedState());
        assertNull(current.getLastNotifiedPeriodEnd());
        assertEquals(NOW, current.getUpdatedAt());
        assertEquals(SubscriptionKind.PAID, dto.kind());
        verify(storeFacade, never()).changePlan(any(), any());

        SubscriptionEvent event = savedEvent();
        assertEquals(SubscriptionEventType.PERIOD_SET, event.getEventType());
        assertEquals(NOW, event.getCreatedAt());
        assertTrue(event.getDetail().contains("COURTESY") && event.getDetail().contains("PAID")
                && event.getDetail().contains("Acuerdo comercial"), event.getDetail());
    }

    @Test
    void setPeriod_withADateInThePast_keepsTheStartNotAfterTheEnd_andIsStillReadOnly() {
        StoreSubscription current = subscription(SubscriptionKind.PAID, NOW.plusDays(9));
        when(subscriptions.findByIdForUpdate(STORE)).thenReturn(Optional.of(current));

        StoreSubscriptionDto dto = service.setPeriod(STORE,
                new SetSubscriptionPeriodCommand(LocalDate.of(2026, 11, 20), "Corrección"));

        LocalDateTime end = LocalDateTime.of(2026, 11, 20, 23, 59, 59);
        assertEquals(end, current.getCurrentPeriodEnd());
        assertEquals(end, current.getCurrentPeriodStart(), "an end before now makes the end the start");
        assertFalse(current.getCurrentPeriodStart().isAfter(current.getCurrentPeriodEnd()));
        assertEquals(SubscriptionStatus.READ_ONLY, dto.status());
    }

    @Test
    void setPeriod_withADateToday_orLater_startsNow() {
        StoreSubscription current = subscription(SubscriptionKind.PAID, NOW.plusDays(9));
        when(subscriptions.findByIdForUpdate(STORE)).thenReturn(Optional.of(current));

        service.setPeriod(STORE, new SetSubscriptionPeriodCommand(NOW.toLocalDate(), "Hoy"));

        assertEquals(NOW, current.getCurrentPeriodStart());
    }

    @Test
    void setPeriod_withNull_isCourtesyWithoutEnd() {
        StoreSubscription current = subscription(SubscriptionKind.PAID, NOW.plusDays(9));
        when(subscriptions.findByIdForUpdate(STORE)).thenReturn(Optional.of(current));

        service.setPeriod(STORE, new SetSubscriptionPeriodCommand(null, "Cortesía"));

        assertEquals(SubscriptionKind.COURTESY, current.getKind());
        assertNull(current.getCurrentPeriodEnd());
        assertEquals(NOW, current.getCurrentPeriodStart());
    }

    @Test
    void setPeriod_withALongReason_keepsTheEventDetailWithinItsColumn() {
        StoreSubscription current = subscription(SubscriptionKind.PAID, NOW.plusDays(9));
        when(subscriptions.findByIdForUpdate(STORE)).thenReturn(Optional.of(current));

        service.setPeriod(STORE, new SetSubscriptionPeriodCommand(LocalDate.of(2027, 1, 31), "x".repeat(500)));

        assertTrue(savedEvent().getDetail().length() <= 500);
    }

    @Test
    void setPeriod_createsTheMissingSubscription_andUnknownStoreIs404() {
        when(subscriptions.findByIdForUpdate(STORE)).thenReturn(Optional.empty());

        StoreSubscriptionDto dto = service.setPeriod(STORE,
                new SetSubscriptionPeriodCommand(LocalDate.of(2027, 1, 31), "Alta manual"));

        ArgumentCaptor<StoreSubscription> saved = ArgumentCaptor.forClass(StoreSubscription.class);
        verify(subscriptions).save(saved.capture());
        assertEquals(STORE, saved.getValue().getStoreId());
        assertEquals(SubscriptionKind.PAID, saved.getValue().getKind());
        assertEquals(NOW, saved.getValue().getCreatedAt());
        assertEquals(STORE, dto.storeId());

        when(subscriptions.findByIdForUpdate(99L)).thenReturn(Optional.empty());
        when(storeFacade.getById(99L)).thenThrow(new EntityNotFoundException("Local no encontrado"));
        assertThrows(EntityNotFoundException.class,
                () -> service.setPeriod(99L, new SetSubscriptionPeriodCommand(null, "x")));
    }

    @Test
    void setPeriod_blankReason_is400() {
        assertThrows(IllegalArgumentException.class,
                () -> service.setPeriod(STORE, new SetSubscriptionPeriodCommand(null, " ")));
    }
}
