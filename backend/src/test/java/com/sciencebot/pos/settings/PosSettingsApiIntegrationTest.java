package com.sciencebot.pos.settings;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.stores.CreateStoreCommand;
import com.sciencebot.pos.stores.StoreFacade;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Whether the point of sale draws product pictures: every store user reads it, only the administrator changes it. */
@SpringBootTest
@Transactional
class PosSettingsApiIntegrationTest {

    private static final String URL = "/api/v1/settings/pos";

    @Autowired private StoreFacade storeFacade;
    @Autowired private SettingsFacade settingsFacade;
    @Autowired private WebApplicationContext context;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        TenantContext.setStoreId(storeFacade.createStore(new CreateStoreCommand("Tienda fotos", null, null,
                "fotos@pos.test", null, null, null)).id());
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    @WithMockUser(roles = "SELLER")
    void aStoreShowsPicturesUntilToldOtherwise() throws Exception {
        mockMvc.perform(get(URL)).andExpect(status().isOk()).andExpect(jsonPath("$.showProductImages").value(true));
    }

    @Test
    @WithMockUser(roles = "ADMINISTRATOR")
    void theAdministratorTurnsThemOff_andSavingTheBusinessDataKeepsThemOff() throws Exception {
        mockMvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content("{\"showProductImages\":false}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.showProductImages").value(false));

        settingsFacade.updateSettings(new UpdateSettingsCommand("Nombre", "Calle 1", "300", null, null, null));

        mockMvc.perform(get(URL)).andExpect(jsonPath("$.showProductImages").value(false));
    }

    @Test
    @WithMockUser(roles = "ADMINISTRATOR")
    void aBodyWithoutTheFlagIsRefused() throws Exception {
        mockMvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isBadRequest());
    }

    @Test
    @WithMockUser(roles = {"SELLER", "SUPERVISOR"})
    void otherRolesCannotChangeIt() throws Exception {
        mockMvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content("{\"showProductImages\":false}"))
                .andExpect(status().isForbidden());
        assertTrue(settingsFacade.getPosSettings().showProductImages());
    }
}
