package com.sciencebot.pos.subscriptions;

import com.sciencebot.pos.config.security.JwtService;
import com.sciencebot.pos.config.security.PosUserDetails;
import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.stores.CreateStoreCommand;
import com.sciencebot.pos.stores.StoreDto;
import com.sciencebot.pos.stores.StoreFacade;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A store whose subscription expired is read-only, but it must still be able to pay: a real JWT goes through the real
 * read-only filter to the checkout endpoint of its own plan request.
 */
@SpringBootTest(properties = {
        "payments.wompi.enabled=true",
        "payments.wompi.environment=sandbox",
        "payments.wompi.public-key=pub_test_PUBLIC",
        "payments.wompi.private-key=prv_test_PRIVATE",
        "payments.wompi.events-secret=test_events_SECRET",
        "payments.wompi.integrity-secret=test_integrity_SECRET"})
@Transactional
class PlanPaymentReadOnlyIntegrationTest {

    @Autowired private WebApplicationContext context;
    @Autowired private StoreFacade storeFacade;
    @Autowired private SubscriptionFacade subscriptionFacade;
    @Autowired private JwtService jwtService;
    @Autowired private JdbcClient jdbc;
    @Autowired private EntityManager entityManager;
    // userServiceImpl is both of these beans: replacing one without the other breaks the context.
    @MockitoBean private UserDetailsService identities;
    @MockitoBean private com.sciencebot.pos.users.UserFacade users;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    @Test
    void anExpiredStore_stillStartsTheCheckoutOfItsPendingRequest() throws Exception {
        jdbc.sql("INSERT INTO plans (code, name, max_additional_users, sort_order, monthly_price) "
                + "SELECT 'ROPLAN', 'Solo lectura', 4, 96, 100 WHERE NOT EXISTS (SELECT 1 FROM plans WHERE code = 'ROPLAN')")
                .update();
        StoreDto store = storeFacade.createStore(new CreateStoreCommand("Tienda vencida", null, null,
                "vencida@planpay.test", null, null, null));
        storeFacade.changeStatus(store.id(), "ACTIVE");
        TenantContext.setStoreId(store.id());
        Long requestId = subscriptionFacade.requestPlan(new CreatePlanRequestCommand("ROPLAN", BillingCycle.MONTHLY)).id();
        TenantContext.clear();
        entityManager.flush();
        LocalDateTime end = LocalDateTime.now().minusDays(90);
        jdbc.sql("UPDATE store_subscriptions SET kind = 'PAID', current_period_start = :start, current_period_end = :end "
                        + "WHERE store_id = :id")
                .param("start", end.minusDays(30)).param("end", end).param("id", store.id()).update();
        entityManager.clear();
        String username = "admin-ro-pay";
        PosUserDetails principal = new PosUserDetails(username, "unused", true,
                List.of(new SimpleGrantedAuthority("ROLE_ADMINISTRATOR")), store.id(), "ACTIVE", 4243L);
        when(identities.loadUserByUsername(username)).thenReturn(principal);
        String bearer = "Bearer " + jwtService.generateToken(principal, "ADMINISTRATOR", store.id());

        mockMvc.perform(post("/api/v1/subscriptions/me/requests/" + requestId + "/checkout")
                        .header("Authorization", bearer))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.amountInCents").value(10000))
                .andExpect(jsonPath("$.checkoutUrl").isString());

        // and an ordinary write is still blocked for the same token
        mockMvc.perform(post("/api/v1/customers").header("Authorization", bearer)
                        .contentType("application/json").content("{\"fullName\":\"Ana\",\"identification\":\"900123456\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("SubscriptionReadOnly"));
    }
}
