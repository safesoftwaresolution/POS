package com.sciencebot.pos.subscriptions;

import com.sciencebot.pos.payments.CheckoutDto;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

/** Public entry point of the subscriptions module. */
public interface SubscriptionFacade {

    /** Subscription of a store with its effective status and its pending plan request, if any. */
    Optional<StoreSubscriptionDto> findForStore(Long storeId);

    /** Back office: every subscription with its effective status and pending request, the earliest end first. */
    List<StoreSubscriptionDto> listAll();

    /**
     * Subscription of the store in context ({@code TenantContext}).
     *
     * @throws jakarta.persistence.EntityNotFoundException when there is no store in context or it has no subscription
     */
    StoreSubscriptionDto getMine();

    /**
     * True only when the effective status is {@link SubscriptionStatus#READ_ONLY}. A store without a subscription
     * row is not restricted (a warning is logged). One primary-key lookup: safe to call on every request.
     */
    boolean isReadOnly(Long storeId);

    /**
     * Store side: the store in context asks for a plan. The plan must have a price for the cycle (it is copied into
     * the request) and the store may have only one PENDING request.
     *
     * @throws IllegalArgumentException unknown plan or no price for the cycle (400)
     * @throws IllegalStateException the store already has a pending request (409)
     * @throws jakarta.persistence.EntityNotFoundException no store in context or no subscription (404)
     */
    PlanRequestDto requestPlan(CreatePlanRequestCommand command);

    /**
     * Store side: pays a plan online in one step. Creates the request (same rules as {@link #requestPlan}) with the
     * channel {@link PlanPaymentChannel#ONLINE} and starts its checkout in the same transaction: when the checkout
     * cannot start, no request is left behind.
     *
     * @throws IllegalArgumentException unknown plan, no price for the cycle or a price of zero (400)
     * @throws IllegalStateException the store already has a pending request or online payments are disabled (409)
     * @throws jakarta.persistence.EntityNotFoundException no store in context or no subscription (404)
     */
    CheckoutDto payPlanOnline(CreatePlanRequestCommand command);

    /**
     * Store side: cancels a PENDING request of the store in context.
     *
     * @throws jakarta.persistence.EntityNotFoundException the request does not exist or belongs to another store
     * @throws IllegalStateException the request is no longer pending
     */
    void cancelRequest(Long requestId);

    /**
     * Store side: starts the online payment of a PENDING request of the store in context (allowed while the store is
     * read-only: an expired store has to be able to pay). The plan request is approved only when the provider
     * confirms the payment (see {@code PaymentApprovedEvent}), never by this call.
     *
     * @throws jakarta.persistence.EntityNotFoundException the request does not exist or belongs to another store
     * @throws IllegalStateException the request is no longer pending, online payments are disabled or a payment is
     *         already in process (409)
     */
    CheckoutDto startPlanRequestCheckout(Long requestId);

    /**
     * Store side: the store comes back from the payment page with the provider's transaction id. Asks the provider
     * (outside any database transaction) and applies the result: an APPROVED payment approves the request with the
     * actor {@code wompi}. Answers the payment state and the current state of the plan request.
     *
     * @throws IllegalStateException online payments are disabled (409)
     * @throws IllegalArgumentException the transaction id has an invalid format (400)
     * @throws jakarta.persistence.EntityNotFoundException the transaction is not a payment of the store in context (404)
     * @throws com.sciencebot.pos.payments.PaymentProviderUnavailableException the provider failed (502)
     */
    PlanPaymentSyncDto syncPlanPayment(String transactionId);

    /** Back office: plan requests, newest first; a null status or channel lists every one. */
    Page<PlanRequestDto> listRequests(PlanRequestStatus status, PlanPaymentChannel channel, Pageable pageable);

    /**
     * Back office: the APPROVED requests whose payment reference equals {@code reference} ignoring case and
     * leading/trailing spaces, newest approval first, at most 10. Used to warn before approving with a repeated
     * reference; it never blocks anything.
     *
     * @throws IllegalArgumentException the reference is null or blank (400)
     */
    List<ReferenceMatchDto> listReferenceMatches(String reference);

    /**
     * Back office: approves a PENDING request. In one transaction it changes the store plan, opens the paid period
     * (from the end of the running period if it has not ended, otherwise from now), records the event and notifies
     * the store.
     *
     * @throws jakarta.persistence.EntityNotFoundException unknown request
     * @throws IllegalStateException the request is not pending, or it is paid online ({@link PlanPaymentChannel#ONLINE}):
     *         only the provider's confirmation approves it
     */
    PlanRequestDto approveRequest(Long requestId, ApprovePlanRequestCommand command);

    /** Back office: rejects a PENDING request with a reason and notifies the store; not one that is paid online (409). */
    PlanRequestDto rejectRequest(Long requestId, RejectPlanRequestCommand command);

    /**
     * Back office: sets the period of a store by hand. A date leaves it PAID until 23:59:59 of that day; null leaves
     * it as a COURTESY with no end. The plan does not change. Creates the subscription when the store has none.
     *
     * @throws jakarta.persistence.EntityNotFoundException unknown store
     */
    StoreSubscriptionDto setPeriod(Long storeId, SetSubscriptionPeriodCommand command);
}
