package com.sciencebot.pos.voicesales;

import com.sciencebot.pos.config.security.JwtService;
import com.sciencebot.pos.config.security.PosUserDetails;
import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.stores.StoreFacade;
import com.sciencebot.pos.users.UserFacade;
import com.sciencebot.pos.voicesales.internal.ports.SaleIntentExtractor;
import com.sciencebot.pos.voicesales.internal.ports.SpeechTranscriber;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.List;

import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"voice-sales.enabled=true", "voice-sales.agent.enabled=true",
        "voice-sales.transcription-provider=fixture", "voice-sales.extraction-provider=fixture",
        "spring.datasource.url=jdbc:h2:mem:voice_per_store;MODE=PostgreSQL", "spring.jpa.show-sql=false"})
class VoiceAssistantPerStoreTest {
    private static final long STORE = 51L;
    private static final String BACKOFFICE = "/api/v1/backoffice/stores/51/voice-assistant";

    @Autowired WebApplicationContext context;
    @Autowired JwtService tokens;
    @Autowired JdbcClient db;
    @MockitoBean UserDetailsService identities;
    @MockitoBean UserFacade users;
    @MockitoBean StoreFacade stores;
    @MockitoBean SpeechTranscriber transcriber;
    @MockitoBean SaleIntentExtractor extractor;
    MockMvc mvc;

    @BeforeEach
    void setup() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
        db.sql("delete from voice_assistant_stores").update();
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    @Test
    void aStoreThatWasNotActivatedCannotUseTheAssistantAndNothingReachesTheProvider() throws Exception {
        String auth = seller();

        mvc.perform(get("/api/v1/voice-sales/availability").header("Authorization", auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false));
        for (String path : List.of("/agent/transcribe", "/preview")) {
            mvc.perform(post("/api/v1/voice-sales" + path).header("Authorization", auth)
                            .contentType("audio/wav").content(new byte[12]))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(post("/api/v1/voice-sales/agent/turn").header("Authorization", auth)
                        .contentType("application/json").content("{\"text\":\"dos cafes\"}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(transcriber, extractor);
    }

    @Test
    void anActivatedStoreIsOfferedTheAssistant() throws Exception {
        db.sql("insert into voice_assistant_stores (store_id, enabled) values (?, true)").param(STORE).update();

        mvc.perform(get("/api/v1/voice-sales/availability").header("Authorization", seller()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(true));
    }

    @Test
    @WithMockUser(roles = "SUPER_ADMIN")
    void thePlatformAdministratorTurnsItOnAndOff() throws Exception {
        mvc.perform(get(BACKOFFICE)).andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.serverEnabled").value(true));
        for (boolean enabled : new boolean[] {true, false}) {
            mvc.perform(put(BACKOFFICE).contentType("application/json").content("{\"enabled\":" + enabled + "}"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(enabled));
            mvc.perform(get(BACKOFFICE)).andExpect(jsonPath("$.enabled").value(enabled));
        }
        mvc.perform(put(BACKOFFICE).contentType("application/json").content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @WithMockUser(roles = "ADMINISTRATOR")
    void aStoreAdministratorCannotActivateItself() throws Exception {
        mvc.perform(put(BACKOFFICE).contentType("application/json").content("{\"enabled\":true}"))
                .andExpect(status().isForbidden());
    }

    private String seller() {
        var principal = new PosUserDetails("voz", "unused", true,
                List.of(new SimpleGrantedAuthority("ROLE_SELLER")), STORE, "ACTIVE");
        when(identities.loadUserByUsername("voz")).thenReturn(principal);
        return "Bearer " + tokens.generateToken(principal, "SELLER", STORE);
    }
}
