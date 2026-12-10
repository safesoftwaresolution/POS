package com.sciencebot.pos.subscriptions.internal.services;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.stores.PlanDto;
import com.sciencebot.pos.stores.StoreDto;
import com.sciencebot.pos.stores.PlanStoreResolver;
import com.sciencebot.pos.stores.StoreFacade;
import org.springframework.security.access.AccessDeniedException;
import com.sciencebot.pos.notifications.CreateNotificationCommand;
import com.sciencebot.pos.notifications.NotificationFacade;
import com.sciencebot.pos.subscriptions.ApprovePlanRequestCommand;
import com.sciencebot.pos.subscriptions.BillingCycle;
import com.sciencebot.pos.subscriptions.CreatePlanRequestCommand;
import com.sciencebot.pos.subscriptions.PlanRequestDto;
import com.sciencebot.pos.subscriptions.RejectPlanRequestCommand;
import com.sciencebot.pos.subscriptions.SetSubscriptionPeriodCommand;
import com.sciencebot.pos.subscriptions.PlanRequestStatus;
import com.sciencebot.pos.subscriptions.ReferenceMatchDto;
import com.sciencebot.pos.subscriptions.StoreSubscriptionDto;
import com.sciencebot.pos.subscriptions.SubscriptionFacade;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
@Transactional(readOnly = true)
class SubscriptionServiceImpl implements SubscriptionFacade {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionServiceImpl.class);
    private static final int MAX_EVENT_DETAIL = 500;
    private static final int MAX_NOTIFICATION_MESSAGE = 500;
    private static final int MAX_REFERENCE_MATCHES = 10;
    private static final String PLAN_PAGE = "/plan";
    private static final String REFERENCE_REQUIRED = "La referencia del pago es obligatoria";

    private final StoreSubscriptionRepository subscriptions;
    private final SubscriptionEventRepository events;
    private final PlanRequestRepository planRequests;
    private final SubscriptionPolicy policy;
    private final StoreSubscriptionMapper subscriptionMapper;
    private final PlanRequestMapper planRequestMapper;
    private final StoreFacade storeFacade;
    private final NotificationFacade notificationFacade;
    private final PlanStoreResolver planStores;

    SubscriptionServiceImpl(StoreSubscriptionRepository subscriptions,
                            SubscriptionEventRepository events,
                            PlanRequestRepository planRequests,
                            SubscriptionPolicy policy,
                            StoreSubscriptionMapper subscriptionMapper,
                            PlanRequestMapper planRequestMapper,
                            StoreFacade storeFacade,
                            NotificationFacade notificationFacade,
                            PlanStoreResolver planStores) {
        this.subscriptions = subscriptions;
        this.events = events;
        this.planRequests = planRequests;
        this.policy = policy;
        this.subscriptionMapper = subscriptionMapper;
        this.planRequestMapper = planRequestMapper;
        this.storeFacade = storeFacade;
        this.notificationFacade = notificationFacade;
        this.planStores = planStores;
    }

    @Override
    public Optional<StoreSubscriptionDto> findForStore(Long storeId) {
        if (storeId == null) {
            return Optional.empty();
        }
        return subscriptions.findById(planStores.planStoreId(storeId)).map(this::toDto);
    }

    @Override
    public StoreSubscriptionDto getMine() {
        Long storeId = TenantContext.getStoreId();
        if (storeId == null) {
            throw new EntityNotFoundException("El usuario no pertenece a un local.");
        }
        return findForStore(storeId)
                .orElseThrow(() -> new EntityNotFoundException("El local no tiene una suscripción."));
    }

    @Override
    public boolean isReadOnly(Long storeId) {
        if (storeId == null) {
            return false;
        }
        Optional<StoreSubscription> subscription = subscriptions.findById(planStores.planStoreId(storeId));
        if (subscription.isEmpty()) {
            log.warn("El local {} no tiene suscripción: no se restringe.", storeId);
            return false;
        }
        return policy.effectiveStatus(subscription.get()) == SubscriptionStatus.READ_ONLY;
    }

    /**
     * Opens the trial of a store that was just approved. Runs inside the approving transaction (it joins it), so a
     * failure rolls the approval back. A store that already has a subscription keeps it.
     */
    @Transactional
    public void startTrial(Long storeId) {
        if (subscriptions.existsById(storeId)) {
            log.info("El local {} ya tiene suscripción: no se abre una prueba nueva.", storeId);
            return;
        }
        LocalDateTime now = policy.now();
        LocalDateTime end = policy.trialEnd(now);

        StoreSubscription subscription = new StoreSubscription();
        subscription.setStoreId(storeId);
        subscription.setKind(SubscriptionKind.TRIAL);
        subscription.setCurrentPeriodStart(now);
        subscription.setCurrentPeriodEnd(end);
        subscription.setCreatedAt(now);
        subscription.setUpdatedAt(now);
        subscriptions.save(subscription);

        recordEvent(storeId, SubscriptionEventType.TRIAL_STARTED,
                "Prueba de " + java.time.Duration.between(now, end).toDays() + " días hasta " + end, now);
    }

    // --- Store side: plan requests ---

    @Override
    @Transactional
    public PlanRequestDto requestPlan(CreatePlanRequestCommand command) {
        if (command == null || command.planCode() == null || command.planCode().isBlank() || command.billingCycle() == null) {
            throw new IllegalArgumentException("El plan y el período de pago son obligatorios.");
        }
        Long storeId = requireOwnPlanStore();
        lockSubscription(storeId);

        PlanDto plan = storeFacade.listPlans().stream()
                .filter(candidate -> candidate.code().equalsIgnoreCase(command.planCode().trim()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Plan inválido: " + command.planCode()));
        BigDecimal price = command.billingCycle() == BillingCycle.MONTHLY ? plan.monthlyPrice() : plan.yearlyPrice();
        if (price == null) {
            throw new IllegalArgumentException("Este plan aún no tiene precio para ese período");
        }
        if (planRequests.findFirstByStoreIdAndStatus(storeId, PlanRequestStatus.PENDING).isPresent()) {
            throw new IllegalStateException("Ya tienes una solicitud de plan pendiente. Cancélala para pedir otra.");
        }

        LocalDateTime now = policy.now();
        PlanRequest request = new PlanRequest();
        request.setStoreId(storeId);
        request.setPlanCode(plan.code());
        request.setBillingCycle(command.billingCycle());
        request.setAmount(price);
        request.setStatus(PlanRequestStatus.PENDING);
        request.setRequestedBy(currentActor());
        request.setCreatedAt(now);
        request = planRequests.save(request);

        recordEvent(storeId, SubscriptionEventType.PLAN_REQUESTED,
                "Plan " + plan.code() + " " + command.billingCycle() + ", monto " + price.toPlainString(), now);
        return toRequestDto(request, plan.name());
    }

    @Override
    @Transactional
    public void cancelRequest(Long requestId) {
        Long storeId = requireOwnPlanStore();
        lockSubscription(storeId);
        PlanRequest request = planRequests.findByIdAndStoreId(requestId, storeId)
                .orElseThrow(() -> new EntityNotFoundException("Solicitud no encontrada con ID: " + requestId));
        requirePending(request);

        LocalDateTime now = policy.now();
        request.setStatus(PlanRequestStatus.CANCELED);
        request.setReviewedBy(currentActor());
        request.setReviewedAt(now);
        planRequests.save(request);
        recordEvent(storeId, SubscriptionEventType.REQUEST_CANCELED,
                "Solicitud del plan " + request.getPlanCode() + " " + request.getBillingCycle() + " cancelada", now);
    }

    // --- Back office ---

    @Override
    public Page<PlanRequestDto> listRequests(PlanRequestStatus status, Pageable pageable) {
        Pageable newestFirst = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by(Sort.Direction.DESC, "id")));
        Page<PlanRequest> page = status == null
                ? planRequests.findAll(newestFirst)
                : planRequests.findByStatus(status, newestFirst);
        Map<Long, String> storeNames = new HashMap<>();
        Map<String, String> planNames = planNames();
        return page.map(request -> planRequestMapper.toDto(request,
                storeNames.computeIfAbsent(request.getStoreId(), id -> storeFacade.getById(id).name()),
                planNames.getOrDefault(request.getPlanCode(), request.getPlanCode())));
    }

    @Override
    public List<ReferenceMatchDto> listReferenceMatches(String reference) {
        String normalized = requireText(reference, REFERENCE_REQUIRED);
        Map<Long, String> storeNames = new HashMap<>();
        Map<String, String> planNames = planNames();
        return planRequests.findApprovedByReference(normalized, PageRequest.of(0, MAX_REFERENCE_MATCHES)).stream()
                .map(request -> planRequestMapper.toReferenceMatch(request,
                        storeNames.computeIfAbsent(request.getStoreId(), id -> storeFacade.getById(id).name()),
                        planNames.getOrDefault(request.getPlanCode(), request.getPlanCode())))
                .toList();
    }

    @Override
    @Transactional
    public PlanRequestDto approveRequest(Long requestId, ApprovePlanRequestCommand command) {
        String reference = requireText(command == null ? null : command.paymentReference(), REFERENCE_REQUIRED);
        PendingRequest locked = lockPending(requestId);
        StoreSubscription subscription = locked.subscription();
        PlanRequest request = locked.request();
        Long storeId = request.getStoreId();
        // A repeated reference is only a warning: the approval goes ahead and the event keeps the mark. Counted after
        // the store lock and before this request changes (it is still PENDING, so it never counts itself).
        long repeated = planRequests.countApprovedByReference(reference);

        // One read of the clock for the whole approval: the period is derived from this instant only.
        LocalDateTime now = policy.now();
        LocalDateTime currentEnd = subscription.getCurrentPeriodEnd();
        LocalDateTime start = currentEnd != null && currentEnd.isAfter(now) ? currentEnd : now;
        LocalDateTime end = request.getBillingCycle() == BillingCycle.MONTHLY ? start.plusMonths(1) : start.plusYears(1);

        storeFacade.changePlan(storeId, request.getPlanCode());

        subscription.setKind(SubscriptionKind.PAID);
        subscription.setCurrentPeriodStart(start);
        subscription.setCurrentPeriodEnd(end);
        subscription.setLastNotifiedState(null);
        subscription.setLastNotifiedPeriodEnd(null);
        subscription.setUpdatedAt(now);
        subscriptions.save(subscription);

        request.setStatus(PlanRequestStatus.APPROVED);
        request.setReviewedBy(currentActor());
        request.setReviewedAt(now);
        request.setPaymentReference(reference);
        request = planRequests.save(request);

        recordEvent(storeId, SubscriptionEventType.REQUEST_APPROVED,
                "Plan " + request.getPlanCode() + " " + request.getBillingCycle() + ", monto "
                        + request.getAmount().toPlainString() + ", vence " + end + ", referencia " + reference
                        + (repeated > 0 ? " | referencia repetida (" + repeated + ")" : ""), now);

        String planName = planNames().getOrDefault(request.getPlanCode(), request.getPlanCode());
        notificationFacade.createNotification(new CreateNotificationCommand(storeId, "PLAN_REQUEST_APPROVED",
                "Plan aprobado",
                abbreviate("Tu solicitud del plan " + planName + " fue aprobada. Tu plan está activo hasta el "
                        + SubscriptionPolicy.formatDate(end) + ".", MAX_NOTIFICATION_MESSAGE),
                PLAN_PAGE));
        return toRequestDto(request, planName);
    }

    @Override
    @Transactional
    public PlanRequestDto rejectRequest(Long requestId, RejectPlanRequestCommand command) {
        String reason = requireText(command == null ? null : command.reason(), "El motivo es obligatorio");
        PendingRequest locked = lockPending(requestId);
        PlanRequest request = locked.request();
        Long storeId = request.getStoreId();
        LocalDateTime now = policy.now();

        request.setStatus(PlanRequestStatus.REJECTED);
        request.setReviewedBy(currentActor());
        request.setReviewedAt(now);
        request.setRejectionReason(reason);
        request = planRequests.save(request);

        recordEvent(storeId, SubscriptionEventType.REQUEST_REJECTED,
                "Plan " + request.getPlanCode() + " " + request.getBillingCycle() + " rechazado. Motivo: " + reason, now);

        String planName = planNames().getOrDefault(request.getPlanCode(), request.getPlanCode());
        notificationFacade.createNotification(new CreateNotificationCommand(storeId, "PLAN_REQUEST_REJECTED",
                "Solicitud de plan rechazada",
                abbreviate("Tu solicitud del plan " + planName + " fue rechazada. Motivo: " + reason,
                        MAX_NOTIFICATION_MESSAGE),
                PLAN_PAGE));
        return toRequestDto(request, planName);
    }

    @Override
    @Transactional
    public StoreSubscriptionDto setPeriod(Long storeId, SetSubscriptionPeriodCommand command) {
        String reason = requireText(command == null ? null : command.reason(), "El motivo es obligatorio");
        if (storeId == null) {
            throw new EntityNotFoundException("Local no encontrado.");
        }
        if (planStores.inheritsPlan(storeId)) {
            throw new IllegalArgumentException("Es una sucursal: su plan es el del local principal. Cámbialo allí.");
        }
        Optional<StoreSubscription> existing = subscriptions.findByIdForUpdate(storeId);
        LocalDateTime now = policy.now();

        StoreSubscription subscription;
        String before;
        if (existing.isPresent()) {
            subscription = existing.get();
            before = describePeriod(subscription.getKind(), subscription.getCurrentPeriodEnd());
        } else {
            storeFacade.getById(storeId); // 404 for an unknown store
            subscription = new StoreSubscription();
            subscription.setStoreId(storeId);
            subscription.setCreatedAt(now);
            before = "sin suscripción";
        }

        LocalDateTime end = command.currentPeriodEnd() == null ? null
                : command.currentPeriodEnd().atTime(LocalTime.of(23, 59, 59));
        subscription.setKind(end == null ? SubscriptionKind.COURTESY : SubscriptionKind.PAID);
        // an end in the past keeps start <= end: the period then starts (and ends) at that end
        subscription.setCurrentPeriodStart(end != null && end.isBefore(now) ? end : now);
        subscription.setCurrentPeriodEnd(end);
        subscription.setLastNotifiedState(null);
        subscription.setLastNotifiedPeriodEnd(null);
        subscription.setUpdatedAt(now);
        subscription = subscriptions.save(subscription);

        recordEvent(storeId, SubscriptionEventType.PERIOD_SET,
                "Antes: " + before + ". Ahora: " + describePeriod(subscription.getKind(), end) + ". Motivo: " + reason, now);
        return toDto(subscription);
    }

    // --- helpers ---

    private record PendingRequest(StoreSubscription subscription, PlanRequest request) {}

    /**
     * Serializes the decision on a request per store: finds the store without loading the request, takes the store's
     * subscription lock, and only then loads the request, so the status read is the one committed by whoever held the
     * lock before. A request that is no longer PENDING is a conflict.
     */
    private PendingRequest lockPending(Long requestId) {
        Long storeId = planRequests.findStoreIdById(requestId)
                .orElseThrow(() -> new EntityNotFoundException("Solicitud no encontrada con ID: " + requestId));
        StoreSubscription subscription = lockSubscription(storeId);
        PlanRequest request = planRequests.findById(requestId)
                .orElseThrow(() -> new EntityNotFoundException("Solicitud no encontrada con ID: " + requestId));
        requirePending(request);
        return new PendingRequest(subscription, request);
    }

    private StoreSubscription lockSubscription(Long storeId) {
        return subscriptions.findByIdForUpdate(storeId)
                .orElseThrow(() -> new EntityNotFoundException("El local no tiene una suscripción."));
    }

    /** Plans are asked for and cancelled only by the store that owns one: a branch inherits the main store's. */
    private Long requireOwnPlanStore() {
        Long storeId = requireStoreInContext();
        if (planStores.inheritsPlan(storeId)) {
            throw new AccessDeniedException("El plan de una sucursal se maneja desde el local principal.");
        }
        return storeId;
    }

    private static Long requireStoreInContext() {
        Long storeId = TenantContext.getStoreId();
        if (storeId == null) {
            throw new EntityNotFoundException("El usuario no pertenece a un local.");
        }
        return storeId;
    }

    private static void requirePending(PlanRequest request) {
        if (request.getStatus() != PlanRequestStatus.PENDING) {
            throw new IllegalStateException("La solicitud ya no está pendiente (estado: " + request.getStatus() + ").");
        }
    }

    private static String requireText(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(message);
        }
        return value.trim();
    }

    private static String describePeriod(SubscriptionKind kind, LocalDateTime end) {
        return kind + (end == null ? " sin fin" : " hasta " + end);
    }

    private static String abbreviate(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max - 1) + "…";
    }

    private PlanRequestDto toRequestDto(PlanRequest request, String planName) {
        return planRequestMapper.toDto(request, storeFacade.getById(request.getStoreId()).name(), planName);
    }

    private Map<String, String> planNames() {
        Map<String, String> names = new HashMap<>();
        storeFacade.listPlans().forEach(plan -> names.put(plan.code(), plan.name()));
        return names;
    }

    private void recordEvent(Long storeId, SubscriptionEventType type, String detail, LocalDateTime at) {
        SubscriptionEvent event = new SubscriptionEvent();
        event.setStoreId(storeId);
        event.setEventType(type);
        event.setDetail(abbreviate(detail, MAX_EVENT_DETAIL));
        event.setPerformedBy(currentActor());
        event.setCreatedAt(at);
        events.save(event);
    }

    private static String currentActor() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null ? authentication.getName() : "system";
    }

    private StoreSubscriptionDto toDto(StoreSubscription subscription) {
        StoreDto store = storeFacade.getById(subscription.getStoreId());
        PlanRequestDto pending = planRequests
                .findFirstByStoreIdAndStatus(subscription.getStoreId(), PlanRequestStatus.PENDING)
                .map(request -> planRequestMapper.toDto(request, store.name(), planName(request.getPlanCode())))
                .orElse(null);
        return subscriptionMapper.toDto(subscription, policy.effectiveStatus(subscription), store.planCode(),
                policy.graceEndsAt(subscription), pending);
    }

    /** The catalog name of a plan, or its code when the plan is no longer listed. */
    private String planName(String planCode) {
        return storeFacade.listPlans().stream()
                .filter(plan -> plan.code().equals(planCode))
                .map(PlanDto::name)
                .findFirst()
                .orElse(planCode);
    }
}
