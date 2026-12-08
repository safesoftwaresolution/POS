package com.sciencebot.pos.payments.internal.services;

import com.sciencebot.pos.payments.CreateCheckoutCommand;
import com.sciencebot.pos.payments.PaymentFacade;
import com.sciencebot.pos.payments.PaymentPurposes;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The test profile keeps Wompi disabled and has no keys: the app starts, the webhook is a 404 and checkouts are 409. */
@SpringBootTest
@AutoConfigureMockMvc
class PaymentsDisabledTest {

    @Autowired private PaymentFacade facade;
    @Autowired private MockMvc mvc;
    @Autowired private ApplicationContext context;

    @Test
    void disabled_webhookIs404_withoutJwt() throws Exception {
        mvc.perform(post("/api/v1/payments/wompi/events").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void disabled_facadeReportsItAndRefusesCheckoutAndSync() {
        assertFalse(facade.isOnlinePaymentEnabled());
        IllegalStateException checkout = assertThrows(IllegalStateException.class, () -> facade.createCheckout(
                new CreateCheckoutCommand(PaymentPurposes.PLAN_REQUEST, 1L, 1L, new BigDecimal("1000"), "a")));
        assertEquals("Los pagos en línea no están disponibles", checkout.getMessage());
        assertThrows(IllegalStateException.class, () -> facade.syncTransaction(1L, "TX-1"));
    }

    @Test
    void disabled_noReconciliationJobIsRegistered() {
        assertEquals(0, context.getBeansOfType(PaymentReconciliationJob.class).size());
    }
}
