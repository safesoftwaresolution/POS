package com.sciencebot.pos.stores;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.stores.internal.entities.StoreEntity;
import com.sciencebot.pos.stores.internal.repositories.StoreRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Whether a store uses the point of sale: on by default, changed only by its administrator. */
@SpringBootTest
class StorePosPreferenceIntegrationTest {

    @Autowired private WebApplicationContext context;
    @Autowired private StoreRepository storeRepository;

    private MockMvc mockMvc;
    private StoreEntity store;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        StoreEntity entity = new StoreEntity();
        entity.setName("Local sin caja");
        entity.setEmail("pos-preference@test.com");
        entity.setStatus("ACTIVE");
        store = storeRepository.saveAndFlush(entity);
        TenantContext.setStoreId(store.getId());
    }

    @AfterEach
    void cleanUp() {
        TenantContext.clear();
        storeRepository.delete(store);
    }

    @Test
    @WithMockUser(roles = "ADMINISTRATOR")
    void aStoreUsesThePosUntilItsAdministratorTurnsItOff() throws Exception {
        mockMvc.perform(get("/api/v1/stores/me/template"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usesPos").value(true));

        mockMvc.perform(patch("/api/v1/stores/me/pos").contentType(MediaType.APPLICATION_JSON).content("{\"usesPos\":false}"))
                .andExpect(status().isNoContent());

        TenantContext.setStoreId(store.getId());
        mockMvc.perform(get("/api/v1/stores/me/template"))
                .andExpect(jsonPath("$.usesPos").value(false));
    }

    @Test
    @WithMockUser(roles = "SELLER")
    void aSellerCannotChangeIt() throws Exception {
        mockMvc.perform(patch("/api/v1/stores/me/pos").contentType(MediaType.APPLICATION_JSON).content("{\"usesPos\":false}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ADMINISTRATOR")
    void aBodyWithoutTheValueIsRejected() throws Exception {
        mockMvc.perform(patch("/api/v1/stores/me/pos").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }
}
