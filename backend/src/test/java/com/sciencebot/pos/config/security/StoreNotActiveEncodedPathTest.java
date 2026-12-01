package com.sciencebot.pos.config.security;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.users.UserFacade;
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
import org.springframework.web.context.WebApplicationContext;

import java.net.URI;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A percent-encoded API prefix ({@code /%61pi/...}) is decoded by the container and dispatched to the real
 * handler, so a store that is not ACTIVE must be blocked exactly as on the plain path.
 */
@SpringBootTest(properties = {"spring.datasource.url=jdbc:h2:mem:encoded_path;MODE=PostgreSQL",
        "spring.jpa.show-sql=false"})
class StoreNotActiveEncodedPathTest {

    private static final String BODY = """
            {"fullName":"Encoded Path","identification":"900123456","email":"encoded@example.invalid",
             "phone":"3100000000","address":"Calle 1"}
            """;

    @Autowired WebApplicationContext context;
    @Autowired JwtService tokens;
    @Autowired JdbcClient db;
    @MockitoBean UserDetailsService identities;
    @MockitoBean UserFacade users;
    MockMvc mvc;

    @BeforeEach
    void setup() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void encodedApiPrefixOfASuspendedStoreIsBlockedAndWritesNothing() throws Exception {
        var principal = new PosUserDetails("encoded-seller", "unused", true,
                List.of(new SimpleGrantedAuthority("ROLE_SELLER")), 77L, "SUSPENDED");
        when(identities.loadUserByUsername("encoded-seller")).thenReturn(principal);
        String auth = "Bearer " + tokens.generateToken(principal, "SELLER", 77L);
        long before = db.sql("select count(*) from customers").query(Long.class).single();

        mvc.perform(post(URI.create("/%61pi/v1/customers")).header("Authorization", auth)
                        .contentType("application/json").content(BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("StoreNotActive"))
                .andExpect(jsonPath("$.status").value("SUSPENDED"));

        assertThat(db.sql("select count(*) from customers").query(Long.class).single()).isEqualTo(before);
    }
}
