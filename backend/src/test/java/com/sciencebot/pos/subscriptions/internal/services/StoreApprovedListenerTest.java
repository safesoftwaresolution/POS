package com.sciencebot.pos.subscriptions.internal.services;

import com.sciencebot.pos.stores.StoreApprovedEvent;
import org.junit.jupiter.api.Test;
import org.springframework.context.event.EventListener;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class StoreApprovedListenerTest {

    @Test
    void onStoreApproved_opensTheTrialOfTheApprovedStore() {
        SubscriptionServiceImpl service = mock(SubscriptionServiceImpl.class);

        new StoreApprovedListener(service).onStoreApproved(new StoreApprovedEvent(5L, "Tienda"));

        verify(service).startTrial(5L);
    }

    @Test
    void onStoreApproved_doesNotSwallowAFailure_soTheApprovalRollsBack() {
        SubscriptionServiceImpl service = mock(SubscriptionServiceImpl.class);
        doThrow(new IllegalStateException("boom")).when(service).startTrial(5L);

        assertThrows(IllegalStateException.class,
                () -> new StoreApprovedListener(service).onStoreApproved(new StoreApprovedEvent(5L, "Tienda")));
    }

    @Test
    void onStoreApproved_isASynchronousListener() throws Exception {
        Method method = StoreApprovedListener.class.getDeclaredMethod("onStoreApproved", StoreApprovedEvent.class);

        assertNotNull(method.getAnnotation(EventListener.class), "plain @EventListener runs in the approving transaction");
        assertNull(method.getAnnotation(org.springframework.transaction.event.TransactionalEventListener.class));
        assertNull(method.getAnnotation(org.springframework.scheduling.annotation.Async.class));
    }
}
