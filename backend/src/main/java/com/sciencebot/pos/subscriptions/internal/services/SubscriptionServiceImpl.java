package com.sciencebot.pos.subscriptions.internal.services;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.stores.PlanDto;
import com.sciencebot.pos.stores.StoreDto;
import com.sciencebot.pos.stores.PlanStoreResolver;
import com.sciencebot.pos.stores.StoreFacade;
import org.springframework.security.access.AccessDeniedException;
import com.sciencebot.pos.notifications.CreateNotificationCommand;
import com.sciencebot.pos.notifications.NotificationFacade;
import com.sciencebot.pos.payments.CheckoutDto;
import com.sciencebot.pos.payments.CreateCheckoutCommand;
import com.sciencebot.pos.payments.PaymentApprovedEvent;
import com.sciencebot.pos.payments.PaymentFacade;
import com.sciencebot.pos.payments.PaymentPurposes;
import com.sciencebot.pos.payments.PaymentSyncDto;
import com.sciencebot.pos.subscriptions.ApprovePlanRequestCommand;
import com.sciencebot.pos.subscriptions.BillingCycle;
import com.sciencebot.pos.subscriptions.CreatePlanRequestCommand;
import com.sciencebot.pos.subscriptions.PlanPaymentChannel;
import com.sciencebot.pos.subscriptions.PlanPaymentSyncDto;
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
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.EnumSet;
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
    private static final String PAID_ONLINE = "Esta solicitud se paga en línea: el plan se activa solo cuando Wompi confirma "
            + "el pago. Si el local quiere pagar de otra forma, debe cancelarla y pedir ayuda a soporte.";
    private static final String REFERENCE_REQUIRED = "La referencia del pago es obligatoria";
    /** Actor of everything a confirmed online payment does (plan request, subscription event, store audit). */
    static final String PAYMENT_ACTOR = "wompi";

    private final StoreSubscriptionRepository subscriptions;
    private final SubscriptionEventRepository events;
    private final PlanRequestRepository planRequests;
    private final SubscriptionPolicy policy;
    private final StoreSubscriptionMapper subscriptionMapper;
    private final PlanRequestMapper planRequestMapper;
    private final StoreFacade storeFacade;
    private final NotificationFacade notificationFacade;
    private final PaymentFacade paymentFacade;
    private final PlanStoreResolver planStores;

    SubscriptionServiceImpl(StoreSubscriptionRepository subscriptions,
                            SubscriptionEventRepository events,
                            PlanRequestRepository planRequests,
                            SubscriptionPolicy policy,
                            StoreSubscriptionMapper subscriptionMapper,
                            PlanRequestMapper planRequestMapper,
                            StoreFacade storeFacade,
                            NotificationFacade notificationFacade,
                            PaymentFacade paymentFacade,
                            PlanStoreResolver planStores) {
        this.subscriptions = subscriptions;
        this.events = events;
        this.planRequests = planRequests;
        this.policy = policy;
        this.subscriptionMapper = subscriptionMapper;
        this.planRequestMapper = planRequestMapper;
        this.storeFacade = storeFacade;
        this.notificationFacade = notificationFacade;
        this.paymentFacade = paymentFacade;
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
    public List<StoreSubscriptionDto> listAll() {
        Map<Long, PlanRequest> pending = new HashMap<>();
        planRequests.findByStatus(PlanRequestStatus.PENDING)
                .forEach(request -> pending.put(request.getStoreId(), request));
        Map<String, String> planNames = planNames();
        boolean onlinePayment = paymentFacade.isOnlinePaymentEnabled();
        // Courtesies (no end) go last.
        Sort earliestEnd = Sort.by(Sort.Order.asc("currentPeriodEnd").nullsLast(), Sort.Order.asc("storeId"));
        return subscriptions.findAll(earliestEnd).stream()
                .map(subscription -> toDto(subscription, storeFacade.getById(subscription.getStoreId()),
                        pending.get(subscription.getStoreId()), planNames, onlinePayment))
                .toList();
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
        return createRequest(command, PlanPaymentChannel.SUPPORT);
    }

    @Override
    @Transactional
    public CheckoutDto payPlanOnline(CreatePlanRequestCommand command) {
        return startPlanRequestCheckout(createRequest(command, PlanPaymentChannel.ONLINE).id());
    }

    private PlanRequestDto createRequest(CreatePlanRequestCommand command, PlanPaymentChannel channel) {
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
        request.setPaymentChannel(channel);
        request.setRequestedBy(currentActor());
        request.setCreatedAt(now);
        request = planRequests.save(request);

        recordEvent(storeId, SubscriptionEventType.PLAN_REQUESTED,
                "Plan " + plan.code() + " " + command.billingCycle() + ", monto " + price.toPlainString()
                        + (channel == PlanPaymentChannel.ONLINE ? ", pago en línea" : ""), now);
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

    @Override
    @Transactional
    public CheckoutDto startPlanRequestCheckout(Long requestId) {
        Long storeId = requireOwnPlanStore();
        PlanRequest request = planRequests.findByIdAndStoreId(requestId, storeId)
                .orElseThrow(() -> new EntityNotFoundException("Solicitud no encontrada con ID: " + requestId));
        requirePending(request);
        return paymentFacade.createCheckout(new CreateCheckoutCommand(PaymentPurposes.PLAN_REQUEST, request.getId(),
                storeId, request.getAmount(), currentActor()));
    }

    /**
     * No transaction on purpose: the provider is queried over HTTP and the payment is applied in its own short
     * transaction (which runs {@link #approveByPayment}); the request status is read after that commit.
     */
    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public PlanPaymentSyncDto syncPlanPayment(String transactionId) {
        Long storeId = requireStoreInContext();
        PaymentSyncDto payment = paymentFacade.syncTransaction(storeId, transactionId);
        PlanRequest request = PaymentPurposes.PLAN_REQUEST.equals(payment.purpose())
                ? planRequests.findByIdAndStoreId(payment.purposeId(), storeId).orElse(null)
                : null;
        return planRequestMapper.toPaymentSync(payment, request);
    }

    // --- Back office ---

    @Override
    public Page<PlanRequestDto> listRequests(PlanRequestStatus status, PlanPaymentChannel channel, Pageable pageable) {
        Pageable newestFirst = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by(Sort.Direction.DESC, "id")));
        Page<PlanRequest> page = planRequests.findByStatusInAndPaymentChannelIn(
                status == null ? EnumSet.allOf(PlanRequestStatus.class) : EnumSet.of(status),
                channel == null ? EnumSet.allOf(PlanPaymentChannel.class) : EnumSet.of(channel), newestFirst);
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
        return approve(lockPending(requestId), reference, null);
    }

    /**
     * Approves the plan request a confirmed online payment pays for, as the actor {@code wompi}. Joins the transaction
     * that marks the payment attempt APPROVED (a synchronous listener). Takes the same store lock, in the same order,
     * as the manual approval, so a payment and a manual decision on the same request run one after the other.
     *
     * <p>A payment that cannot be applied (the request is no longer pending, belongs to another store or has another
     * amount) never throws: that would roll the payment back and make the provider retry forever. It leaves a
     * {@code PAYMENT_UNAPPLIED} event and an ERROR log instead, for a manual refund or adjustment.
     */
    @Transactional
    public void approveByPayment(PaymentApprovedEvent event) {
        Long storeId = event.storeId();
        Optional<StoreSubscription> subscription = subscriptions.findByIdForUpdate(storeId);
        Optional<PlanRequest> request = subscription.isEmpty() ? Optional.empty() : planRequests.findById(event.purposeId());
        // A branch runs on the main store's plan and changePlan refuses it by throwing: the store may have become one
        // while the payment was in process.
        String problem = planStores.inheritsPlan(storeId)
                ? "el local ahora es una sucursal y usa el plan de su local principal"
                : paymentProblem(subscription, request, event);
        if (problem != null) {
            log.error("Pago {} (transacción {}) aprobado en Wompi pero no aplicado al local {}: {}. "
                            + "Requiere reembolso o ajuste manual.",
                    event.reference(), event.providerTransactionId(), storeId, problem);
            recordEvent(storeId, SubscriptionEventType.PAYMENT_UNAPPLIED,
                    "Pago aprobado no aplicado. Referencia " + event.reference() + ", transacción "
                            + event.providerTransactionId() + ", solicitud " + event.purposeId() + ". Motivo: " + problem,
                    policy.now(), PAYMENT_ACTOR);
            return;
        }
        approve(new PendingRequest(subscription.get(), request.get()), event.providerTransactionId(), PAYMENT_ACTOR);
    }

    /** Why a confirmed payment cannot approve its request, or null when it can. */
    private static String paymentProblem(Optional<StoreSubscription> subscription, Optional<PlanRequest> request,
                                         PaymentApprovedEvent event) {
        if (subscription.isEmpty()) {
            return "el local no tiene suscripción";
        }
        if (request.isEmpty()) {
            return "la solicitud no existe";
        }
        PlanRequest found = request.get();
        if (!event.storeId().equals(found.getStoreId())) {
            return "la solicitud es de otro local";
        }
        if (found.getStatus() != PlanRequestStatus.PENDING) {
            return "la solicitud ya no está pendiente (estado: " + found.getStatus() + ")";
        }
        try {
            if (found.getAmount().movePointRight(2).longValueExact() != event.amountInCents()) {
                return "el monto pagado (" + event.amountInCents() + " centavos) no coincide con el de la solicitud ("
                        + found.getAmount().toPlainString() + ")";
            }
        } catch (ArithmeticException fractionOfACent) {
            return "el monto de la solicitud no es un valor válido en centavos";
        }
        return null;
    }

    /**
     * The one approval path, manual and by payment: the same period arithmetic, plan change, event and notification.
     * {@code actor} null means the authenticated user (manual approval); otherwise it is passed explicitly everywhere
     * (the payment has no session: the security context there holds the anonymous token of the public webhook).
     */
    private PlanRequestDto approve(PendingRequest locked, String reference, String actor) {
        StoreSubscription subscription = locked.subscription();
        PlanRequest request = locked.request();
        Long storeId = request.getStoreId();
        String by = actor != null ? actor : currentActor();
        // A repeated reference is only a warning: the approval goes ahead and the event keeps the mark. Counted after
        // the store lock and before this request changes (it is still PENDING, so it never counts itself).
        long repeated = planRequests.countApprovedByReference(reference);

        // One read of the clock for the whole approval: the period is derived from this instant only.
        LocalDateTime now = policy.now();
        LocalDateTime currentEnd = subscription.getCurrentPeriodEnd();
        LocalDateTime start = currentEnd != null && currentEnd.isAfter(now) ? currentEnd : now;
        LocalDateTime end = request.getBillingCycle() == BillingCycle.MONTHLY ? start.plusMonths(1) : start.plusYears(1);

        if (actor == null) {
            storeFacade.changePlan(storeId, request.getPlanCode());
        } else {
            storeFacade.changePlan(storeId, request.getPlanCode(), actor);
        }

        subscription.setKind(SubscriptionKind.PAID);
        subscription.setCurrentPeriodStart(start);
        subscription.setCurrentPeriodEnd(end);
        subscription.setLastNotifiedState(null);
        subscription.setLastNotifiedPeriodEnd(null);
        subscription.setUpdatedAt(now);
        subscriptions.save(subscription);

        request.setStatus(PlanRequestStatus.APPROVED);
        request.setReviewedBy(by);
        request.setReviewedAt(now);
        request.setPaymentReference(reference);
        request = planRequests.save(request);

        recordEvent(storeId, SubscriptionEventType.REQUEST_APPROVED,
                "Plan " + request.getPlanCode() + " " + request.getBillingCycle() + ", monto "
                        + request.getAmount().toPlainString() + ", vence " + end + ", referencia " + reference
                        + (repeated > 0 ? " | referencia repetida (" + repeated + ")" : ""), now, by);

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
     * lock before. A request that is no longer PENDING is a conflict, and so is one paid online: nobody reviews it, the
     * provider's confirmation approves it ({@link #approveByPayment}).
     */
    private PendingRequest lockPending(Long requestId) {
        Long storeId = planRequests.findStoreIdById(requestId)
                .orElseThrow(() -> new EntityNotFoundException("Solicitud no encontrada con ID: " + requestId));
        StoreSubscription subscription = lockSubscription(storeId);
        PlanRequest request = planRequests.findById(requestId)
                .orElseThrow(() -> new EntityNotFoundException("Solicitud no encontrada con ID: " + requestId));
        requirePending(request);
        if (request.getPaymentChannel() == PlanPaymentChannel.ONLINE) {
            throw new IllegalStateException(PAID_ONLINE);
        }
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
        recordEvent(storeId, type, detail, at, currentActor());
    }

    private void recordEvent(Long storeId, SubscriptionEventType type, String detail, LocalDateTime at, String actor) {
        SubscriptionEvent event = new SubscriptionEvent();
        event.setStoreId(storeId);
        event.setEventType(type);
        event.setDetail(abbreviate(detail, MAX_EVENT_DETAIL));
        event.setPerformedBy(actor);
        event.setCreatedAt(at);
        events.save(event);
    }

    private static String currentActor() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null ? authentication.getName() : "system";
    }

    private StoreSubscriptionDto toDto(StoreSubscription subscription) {
        PlanRequest pending = planRequests
                .findFirstByStoreIdAndStatus(subscription.getStoreId(), PlanRequestStatus.PENDING)
                .orElse(null);
        return toDto(subscription, storeFacade.getById(subscription.getStoreId()), pending,
                pending == null ? Map.of() : planNames(), paymentFacade.isOnlinePaymentEnabled());
    }

    /** {@code planNames} resolves the pending request's plan; a plan no longer listed shows its code. */
    private StoreSubscriptionDto toDto(StoreSubscription subscription, StoreDto store, PlanRequest pending,
                                       Map<String, String> planNames, boolean onlinePayment) {
        PlanRequestDto pendingDto = pending == null ? null : planRequestMapper.toDto(pending, store.name(),
                planNames.getOrDefault(pending.getPlanCode(), pending.getPlanCode()));
        return subscriptionMapper.toDto(subscription, policy.effectiveStatus(subscription), store.planCode(),
                policy.graceEndsAt(subscription), pendingDto, onlinePayment);
    }
}
