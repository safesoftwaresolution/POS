package com.sciencebot.pos.subscriptions;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.stores.CreateStoreCommand;
import com.sciencebot.pos.stores.StoreDto;
import com.sciencebot.pos.stores.StoreFacade;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Runs without a test transaction: what is proved is that a checkout that cannot start leaves no request behind. */
@SpringBootTest
class PlanOnlinePaymentRollbackTest {

    @Autowired private StoreFacade storeFacade;
    @Autowired private JdbcClient jdbc;
    @Autowired private WebApplicationContext context;

    @Test
    void payOnline_withOnlinePaymentsDisabled_is409AndLeavesNoRequestBehind() throws Exception {
        MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        jdbc.sql("INSERT INTO plans (code, name, max_additional_users, sort_order, monthly_price) "
                + "VALUES ('OFFPLAN2', 'Sin pagos 2', 4, 94, 100)").update();
        StoreDto own = storeFacade.createStore(new CreateStoreCommand("Tienda sin pagos 2", null, null,
                "sinpagos2@planpay.test", null, null, null));
        try {
            storeFacade.changeStatus(own.id(), "ACTIVE");
            TenantContext.setStoreId(own.id());
            mockMvc.perform(post("/api/v1/subscriptions/me/checkout").with(user("dueno").roles("ADMINISTRATOR"))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"planCode\":\"OFFPLAN2\",\"billingCycle\":\"MONTHLY\"}"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value("Los pagos en línea no están disponibles"));

            assertEquals(0L, jdbc.sql("SELECT COUNT(*) FROM plan_requests WHERE store_id = ?")
                    .param(own.id()).query(Long.class).single());
        } finally {
            TenantContext.clear();
            for (String table : List.of("notifications", "plan_requests", "subscription_events", "store_subscriptions")) {
                jdbc.sql("DELETE FROM " + table + " WHERE store_id = ?").param(own.id()).update();
            }
            storeFacade.deleteStore(own.id(), own.name());
            jdbc.sql("DELETE FROM plans WHERE code = 'OFFPLAN2'").update();
        }
    }
}
