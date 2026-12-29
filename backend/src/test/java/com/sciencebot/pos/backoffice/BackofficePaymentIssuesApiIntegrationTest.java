package com.sciencebot.pos.backoffice;

import com.sciencebot.pos.stores.CreateStoreCommand;
import com.sciencebot.pos.stores.StoreFacade;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.sql.Timestamp;
import java.time.LocalDateTime;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** SUPER_ADMIN finding the online payments that were charged, or may have been, without activating a plan. */
@SpringBootTest
@Transactional
class BackofficePaymentIssuesApiIntegrationTest {

    private static final String URL = "/api/v1/backoffice/payments/issues";

    @Autowired private StoreFacade storeFacade;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private WebApplicationContext context;

    private MockMvc mockMvc;
    private long store;
    private int day;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        store = storeFacade.createStore(new CreateStoreCommand("Tienda cobros", null, null, "cobros@issues.test",
                null, null, null)).id();
        day = 1;
    }

    private long request(String status, String paymentReference) {
        jdbc.update("INSERT INTO plan_requests (store_id, plan_code, billing_cycle, amount, status, requested_by, "
                + "created_at, payment_reference) VALUES (?, 'PRO', 'MONTHLY', 99900, ?, 'ana', ?, ?)",
                store, status, Timestamp.valueOf(LocalDateTime.of(2026, 1, 1, 8, 0)), paymentReference);
        return jdbc.queryForObject("SELECT MAX(id) FROM plan_requests", Long.class);
    }

    /** Each attempt ends one day after the previous one. */
    private void attempt(String reference, String transactionId, String status, long requestId) {
        Timestamp at = Timestamp.valueOf(LocalDateTime.of(2026, 1, day++, 10, 0));
        jdbc.update("INSERT INTO payment_attempts (reference, purpose, purpose_id, store_id, amount_in_cents, currency, "
                + "environment, status, provider_transaction_id, created_at, updated_at, finalized_at) "
                + "VALUES (?, 'PLAN_REQUEST', ?, ?, 9990000, 'COP', 'SANDBOX', ?, ?, ?, ?, ?)",
                reference, requestId, store, status, transactionId, at, at, "PENDING".equals(status) ? null : at);
    }

    @Test
    @WithMockUser(roles = "SUPER_ADMIN")
    void listsPaymentsThatActivatedNothing_newestFirst_withTheReason() throws Exception {
        long paid = request("APPROVED", "TX-1");
        attempt("PLAN-A", "TX-1", "APPROVED", paid);           // the payment that activated the plan
        attempt("PLAN-B", "TX-2", "APPROVED", paid);           // paid twice
        attempt("PLAN-C", "TX-3", "APPROVED", request("CANCELED", null));
        attempt("PLAN-D", "TX-4", "MISMATCH", request("PENDING", null));
        attempt("PLAN-E", "TX-5", "APPROVED", 999_999_999L);   // its request is gone
        long open = request("PENDING", null);
        attempt("PLAN-F", "TX-6", "DECLINED", open);
        attempt("PLAN-G", "TX-7", "PENDING", open);
        attempt("PLAN-H", null, "PENDING", open);

        mockMvc.perform(get(URL)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].reference").value("PLAN-E"))
                .andExpect(jsonPath("$[0].reason").value("REQUEST_MISSING"))
                .andExpect(jsonPath("$[1].reference").value("PLAN-D"))
                .andExpect(jsonPath("$[1].reason").value("AMOUNT_MISMATCH"))
                .andExpect(jsonPath("$[2].reference").value("PLAN-C"))
                .andExpect(jsonPath("$[2].reason").value("REQUEST_NOT_APPROVED"))
                .andExpect(jsonPath("$[2].requestStatus").value("CANCELED"))
                .andExpect(jsonPath("$[3].reference").value("PLAN-B"))
                .andExpect(jsonPath("$[3].reason").value("APPROVED_BY_ANOTHER_PAYMENT"))
                .andExpect(jsonPath("$[3].transactionId").value("TX-2"))
                .andExpect(jsonPath("$[3].storeId").value(store))
                .andExpect(jsonPath("$[3].storeName").value("Tienda cobros"))
                .andExpect(jsonPath("$[3].amount").value(99900.0))
                .andExpect(jsonPath("$[3].environment").value("SANDBOX"))
                .andExpect(jsonPath("$[3].finalizedAt").value("2026-01-02T10:00:00"));
    }

    @Test
    @WithMockUser(roles = "SUPER_ADMIN")
    void isEmptyWhenEveryPaymentActivatedItsPlan() throws Exception {
        attempt("PLAN-A", "TX-1", "APPROVED", request("APPROVED", "TX-1"));

        mockMvc.perform(get(URL)).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMINISTRATOR", "SUPERVISOR", "SELLER"})
    void isForbiddenForStoreRoles(String role) throws Exception {
        mockMvc.perform(get(URL).with(user("local").roles(role))).andExpect(status().isForbidden());
    }
}
