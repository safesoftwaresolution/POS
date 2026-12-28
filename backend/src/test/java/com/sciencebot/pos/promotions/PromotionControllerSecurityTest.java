package com.sciencebot.pos.promotions;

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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Only the store administrator manages promotions and the switch; every role that sells reads what the POS offers. */
@SpringBootTest
class PromotionControllerSecurityTest {

    private static final String BODY = """
            {"name":"Vecino","amount":1000}
            """;

    @Autowired
    private WebApplicationContext context;
    @MockitoBean
    private PromotionFacade promotions;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    private static PromotionDto vecino() {
        return new PromotionDto(7L, "Vecino", new BigDecimal("1000.00"));
    }

    @Test
    @WithMockUser(roles = "ADMINISTRATOR")
    void administrator_managesPromotionsAndTheSwitch() throws Exception {
        when(promotions.list()).thenReturn(new PromotionCatalogDto(true, List.of(vecino())));
        when(promotions.create(any())).thenReturn(vecino());
        when(promotions.update(anyLong(), any())).thenReturn(vecino());

        mockMvc.perform(get("/api/v1/promotions")).andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.promotions[0].name").value("Vecino"))
                .andExpect(jsonPath("$.promotions[0].amount").value(1000.00));
        mockMvc.perform(post("/api/v1/promotions").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(7));
        mockMvc.perform(put("/api/v1/promotions/7").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/v1/promotions/7")).andExpect(status().isNoContent());
        mockMvc.perform(patch("/api/v1/promotions/enabled").contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true}"))
                .andExpect(status().isNoContent());

        verify(promotions).delete(7L);
        verify(promotions).setEnabled(true);
    }

    @Test
    @WithMockUser(roles = "SELLER")
    void seller_readsWhatThePosOffersButManagesNothing() throws Exception {
        when(promotions.listForPos()).thenReturn(new PromotionCatalogDto(true, List.of(vecino())));

        mockMvc.perform(get("/api/v1/promotions/pos")).andExpect(status().isOk())
                .andExpect(jsonPath("$.promotions[0].id").value(7));
        mockMvc.perform(get("/api/v1/promotions")).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/promotions").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/promotions/7").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/v1/promotions/7")).andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/v1/promotions/enabled").contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true}"))
                .andExpect(status().isForbidden());

        verify(promotions, never()).create(any());
        verify(promotions, never()).update(anyLong(), any());
        verify(promotions, never()).delete(anyLong());
        verify(promotions, never()).setEnabled(anyBoolean());
    }

    @Test
    @WithMockUser(roles = "SUPERVISOR")
    void supervisor_readsWhatThePosOffers() throws Exception {
        when(promotions.listForPos()).thenReturn(new PromotionCatalogDto(false, List.of()));

        mockMvc.perform(get("/api/v1/promotions/pos")).andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));
        mockMvc.perform(get("/api/v1/promotions")).andExpect(status().isForbidden());
    }
}
