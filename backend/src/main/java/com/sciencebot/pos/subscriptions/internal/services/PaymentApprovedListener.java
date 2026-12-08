package com.sciencebot.pos.subscriptions.internal.services;

import com.sciencebot.pos.payments.PaymentApprovedEvent;
import com.sciencebot.pos.payments.PaymentPurposes;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Approves the plan request a confirmed online payment pays for. A plain (synchronous) listener on purpose: it runs in
 * the transaction that marks the payment attempt APPROVED, so the payment and the plan change commit together or not
 * at all.
 */
@Component
class PaymentApprovedListener {

    private final SubscriptionServiceImpl subscriptionService;

    PaymentApprovedListener(SubscriptionServiceImpl subscriptionService) {
        this.subscriptionService = subscriptionService;
    }

    @EventListener
    void onPaymentApproved(PaymentApprovedEvent event) {
        if (PaymentPurposes.PLAN_REQUEST.equals(event.purpose())) {
            subscriptionService.approveByPayment(event);
        }
    }
}
