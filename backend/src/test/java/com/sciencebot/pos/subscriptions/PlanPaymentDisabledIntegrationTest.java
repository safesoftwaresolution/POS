package com.sciencebot.pos.subscriptions;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.stores.CreateStoreCommand;
import com.sciencebot.pos.stores.StoreDto;
import com.sciencebot.pos.stores.StoreFacade;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The test profile has Wompi disabled: the plan endpoints say so and the store is told it cannot pay online. */
@SpringBootTest
@Transactional
class PlanPaymentDisabledIntegrationTest {

    @Autowired private StoreFacade storeFacade;
    @Autowired private SubscriptionFacade subscriptionFacade;
    @Autowired private JdbcClient jdbc;
    @Autowired private WebApplicationContext context;

    private MockMvc mockMvc;
    private StoreDto store;
    private Long requestId;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        jdbc.sql("INSERT INTO plans (code, name, max_additional_users, sort_order, monthly_price) "
                + "SELECT 'OFFPLAN', 'Sin pagos', 4, 95, 100 WHERE NOT EXISTS (SELECT 1 FROM plans WHERE code = 'OFFPLAN')")
                .update();
        store = storeFacade.createStore(new CreateStoreCommand("Tienda sin pagos", null, null,
                "sinpagos@planpay.test", null, null, null));
        storeFacade.changeStatus(store.id(), "ACTIVE");
        TenantContext.setStoreId(store.id());
        requestId = subscriptionFacade.requestPlan(new CreatePlanRequestCommand("OFFPLAN", BillingCycle.MONTHLY)).id();
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void checkout_withOnlinePaymentsDisabled_is409() throws Exception {
        mockMvc.perform(post("/api/v1/subscriptions/me/requests/" + requestId + "/checkout")
                        .with(user("dueno").roles("ADMINISTRATOR")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Los pagos en línea no están disponibles"));
    }

    @Test
    void sync_withOnlinePaymentsDisabled_is409() throws Exception {
        mockMvc.perform(post("/api/v1/subscriptions/me/payments/sync").with(user("dueno").roles("ADMINISTRATOR"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"transactionId\":\"TX-1\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Los pagos en línea no están disponibles"));
    }

    @Test
    void getMine_announcesThatOnlinePaymentIsNotAvailable() throws Exception {
        mockMvc.perform(get("/api/v1/subscriptions/me").with(user("dueno").roles("ADMINISTRATOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pendingRequest.id").value(requestId))
                .andExpect(jsonPath("$.onlinePaymentAvailable").value(false));
    }
}
