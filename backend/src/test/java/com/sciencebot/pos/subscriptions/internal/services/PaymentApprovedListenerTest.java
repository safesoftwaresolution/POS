package com.sciencebot.pos.subscriptions.internal.services;

import com.sciencebot.pos.payments.PaymentApprovedEvent;
import com.sciencebot.pos.payments.PaymentPurposes;
import org.junit.jupiter.api.Test;
import org.springframework.context.event.EventListener;
import org.springframework.transaction.event.TransactionalEventListener;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class PaymentApprovedListenerTest {

    private static PaymentApprovedEvent event(String purpose) {
        return new PaymentApprovedEvent("PLAN-9-ABC", purpose, 9L, 5L, 10000L, "TX-1");
    }

    @Test
    void onPaymentApproved_approvesThePlanRequestOfAPlanRequestPayment() {
        SubscriptionServiceImpl service = mock(SubscriptionServiceImpl.class);
        PaymentApprovedEvent event = event(PaymentPurposes.PLAN_REQUEST);

        new PaymentApprovedListener(service).onPaymentApproved(event);

        verify(service).approveByPayment(event);
    }

    @Test
    void onPaymentApproved_ignoresPaymentsForOtherPurposes() {
        SubscriptionServiceImpl service = mock(SubscriptionServiceImpl.class);

        new PaymentApprovedListener(service).onPaymentApproved(event("SALE"));

        verifyNoInteractions(service);
    }

    @Test
    void onPaymentApproved_doesNotSwallowAFailure_soThePaymentRollsBack() {
        SubscriptionServiceImpl service = mock(SubscriptionServiceImpl.class);
        PaymentApprovedEvent event = event(PaymentPurposes.PLAN_REQUEST);
        doThrow(new IllegalStateException("boom")).when(service).approveByPayment(event);

        assertThrows(IllegalStateException.class, () -> new PaymentApprovedListener(service).onPaymentApproved(event));
    }

    @Test
    void onPaymentApproved_isASynchronousListener() throws Exception {
        Method method = PaymentApprovedListener.class.getDeclaredMethod("onPaymentApproved", PaymentApprovedEvent.class);

        assertNotNull(method.getAnnotation(EventListener.class), "plain @EventListener runs in the payment transaction");
        assertNull(method.getAnnotation(TransactionalEventListener.class));
    }
}
