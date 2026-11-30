package com.sciencebot.pos.config.security;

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
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.nio.charset.StandardCharsets;
import java.net.URI;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A real JWT through the real filter and the real subscriptions module: expired plan means reads only. */
@SpringBootTest
@Transactional
class SubscriptionReadOnlyIntegrationTest {

    private static final String READ_ONLY_BODY = "{\"error\":\"SubscriptionReadOnly\",\"message\":"
            + "\"Tu suscripción venció. Puedes consultar tu información; para registrar operaciones renueva tu plan en Mi plan.\"}";
    private static final long ADMIN_ID = 4242L;
    private static final String CUSTOMER = "{\"fullName\":\"Ana Pérez\",\"identification\":\"900123456\"}";

    @Autowired private WebApplicationContext context;
    @Autowired private StoreFacade storeFacade;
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

    /** An ACTIVE store (approval opens its trial) and a bearer token of its administrator. */
    private record Session(long storeId, String bearer) { }

    private Session activeStoreWithAdmin(String tag) {
        StoreDto store = storeFacade.createStore(new CreateStoreCommand("Tienda " + tag, null, null,
                tag + "@readonly.test", null, null, null));
        storeFacade.changeStatus(store.id(), "ACTIVE");
        String username = "admin-" + tag;
        PosUserDetails principal = new PosUserDetails(username, "unused", true,
                List.of(new SimpleGrantedAuthority("ROLE_ADMINISTRATOR")), store.id(), "ACTIVE", ADMIN_ID);
        when(identities.loadUserByUsername(username)).thenReturn(principal);
        return new Session(store.id(), "Bearer " + jwtService.generateToken(principal, "ADMINISTRATOR", store.id()));
    }

    /** Makes the subscription PAID with its period ended long ago (past the grace days: READ_ONLY). */
    private void expire(long storeId) {
        entityManager.flush();
        LocalDateTime end = LocalDateTime.now().minusDays(90);
        jdbc.sql("UPDATE store_subscriptions SET kind = 'PAID', current_period_start = :start, current_period_end = :end "
                        + "WHERE store_id = :id")
                .param("start", end.minusDays(30)).param("end", end).param("id", storeId).update();
        entityManager.clear();
    }

    @Test
    void readOnlyStore_cannotWrite_butCanStillRead() throws Exception {
        Session session = activeStoreWithAdmin("ro1");
        expire(session.storeId());

        MvcResult blocked = mockMvc.perform(post("/api/v1/customers").header("Authorization", session.bearer())
                        .contentType("application/json").content(CUSTOMER))
                .andExpect(status().isForbidden()).andReturn();
        assertEquals(READ_ONLY_BODY, blocked.getResponse().getContentAsString(StandardCharsets.UTF_8));

        mockMvc.perform(get("/api/v1/customers").header("Authorization", session.bearer()))
                .andExpect(status().isOk());
    }

    @Test
    void readOnlyStore_stillReachesTheOwnPlanEndpoints() throws Exception {
        Session session = activeStoreWithAdmin("ro2");
        expire(session.storeId());

        MvcResult result = mockMvc.perform(post("/api/v1/subscriptions/me/requests")
                        .header("Authorization", session.bearer())
                        .contentType("application/json").content("{\"planCode\":\"PRO\",\"billingCycle\":\"MONTHLY\"}"))
                .andReturn();
        assertFalse(result.getResponse().getContentAsString(StandardCharsets.UTF_8).contains("SubscriptionReadOnly"),
                "the filter must let the plan request through (any status but the read-only 403)");
    }

    @Test
    void readOnlyStore_userCanChangeTheirOwnPassword_butNotAnotherUsers() throws Exception {
        Session session = activeStoreWithAdmin("ro4");
        expire(session.storeId());
        String body = "{\"newPassword\":\"Password123\"}";

        MvcResult own = mockMvc.perform(patch("/api/v1/users/" + ADMIN_ID + "/password")
                        .header("Authorization", session.bearer()).contentType("application/json").content(body))
                .andReturn();
        assertFalse(own.getResponse().getContentAsString(StandardCharsets.UTF_8).contains("SubscriptionReadOnly"),
                "the own-password change must get past the read-only filter");

        MvcResult other = mockMvc.perform(patch("/api/v1/users/" + (ADMIN_ID + 1) + "/password")
                        .header("Authorization", session.bearer()).contentType("application/json").content(body))
                .andExpect(status().isForbidden()).andReturn();
        assertEquals(READ_ONLY_BODY, other.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    @Test
    void readOnlyStore_percentEncodedApiPrefixIsStillBlockedAndWritesNothing() throws Exception {
        Session session = activeStoreWithAdmin("ro5");
        expire(session.storeId());
        long before = jdbc.sql("SELECT COUNT(*) FROM customers WHERE store_id = :id")
                .param("id", session.storeId()).query(Long.class).single();

        // URI.create keeps the raw encoding: the container decodes it to /api/v1/customers and dispatches it.
        for (String raw : List.of("/%61pi/v1/customers", "/ap%69/v1/customers")) {
            MvcResult blocked = mockMvc.perform(post(URI.create(raw)).header("Authorization", session.bearer())
                            .contentType("application/json").content(CUSTOMER))
                    .andExpect(status().isForbidden()).andReturn();
            assertEquals(READ_ONLY_BODY, blocked.getResponse().getContentAsString(StandardCharsets.UTF_8));
        }

        entityManager.flush();
        assertEquals(before, jdbc.sql("SELECT COUNT(*) FROM customers WHERE store_id = :id")
                .param("id", session.storeId()).query(Long.class).single());
    }

    @Test
    void activeSubscription_canWrite() throws Exception {
        Session session = activeStoreWithAdmin("ro3");

        mockMvc.perform(post("/api/v1/customers").header("Authorization", session.bearer())
                        .contentType("application/json").content(CUSTOMER))
                .andExpect(status().isCreated());
    }
}
