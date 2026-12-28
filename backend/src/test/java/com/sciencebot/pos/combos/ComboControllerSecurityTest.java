package com.sciencebot.pos.combos;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.math.BigDecimal;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Only the store administrator manages combos; every role that sells can read the ones the POS offers. */
@SpringBootTest
class ComboControllerSecurityTest {

    private static final String BODY = """
            {"name":"Combo Desayuno","salePrice":10000,"taxRate":19,"components":[{"productId":1,"quantity":1}]}
            """;

    @Autowired
    private WebApplicationContext context;
    @MockitoBean
    private ComboFacade combos;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    private static ComboDto combo() {
        return new ComboDto(7L, "Combo Desayuno", new BigDecimal("10000"), new BigDecimal("19.00"), true,
                List.of(new ComboComponentDto(1L, "Café", null, null, 1, 1, new BigDecimal("4000"), true)),
                new BigDecimal("4000"), true);
    }

    @Test
    @WithMockUser(roles = "ADMINISTRATOR")
    void administrator_managesCombos() throws Exception {
        when(combos.list()).thenReturn(List.of(combo()));
        when(combos.create(any())).thenReturn(combo());
        when(combos.update(anyLong(), any())).thenReturn(combo());

        mockMvc.perform(get("/api/v1/combos")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Combo Desayuno"))
                .andExpect(jsonPath("$[0].components[0].productName").value("Café"));
        mockMvc.perform(post("/api/v1/combos").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(7));
        mockMvc.perform(put("/api/v1/combos/7").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/v1/combos/7/status").contentType(MediaType.APPLICATION_JSON).content("{\"active\":false}"))
                .andExpect(status().isNoContent());
        verify(combos).changeStatus(7L, false);
    }

    @Test
    @WithMockUser(roles = "SUPERVISOR")
    void supervisor_cannotManageCombos() throws Exception {
        assertManagementForbidden();
    }

    @Test
    @WithMockUser(roles = "SELLER")
    void seller_cannotManageCombos() throws Exception {
        assertManagementForbidden();
    }

    @Test
    @WithMockUser(roles = "SELLER")
    void seller_readsTheCombosThePosOffers() throws Exception {
        when(combos.listForPos()).thenReturn(List.of(combo()));

        mockMvc.perform(get("/api/v1/combos/pos")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].salePrice").value(10000));
    }

    private void assertManagementForbidden() throws Exception {
        mockMvc.perform(get("/api/v1/combos")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/combos/7")).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/combos").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/combos/7").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/v1/combos/7/status").contentType(MediaType.APPLICATION_JSON).content("{\"active\":false}"))
                .andExpect(status().isForbidden());
        verify(combos, never()).create(any());
        verify(combos, never()).update(anyLong(), any());
        verify(combos, never()).changeStatus(anyLong(), anyBoolean());
    }
}
