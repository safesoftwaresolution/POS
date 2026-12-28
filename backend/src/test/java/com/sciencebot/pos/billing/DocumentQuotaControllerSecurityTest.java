package com.sciencebot.pos.billing;

import com.sciencebot.pos.billing.dto.DocumentQuotaDto;
import com.sciencebot.pos.billing.internal.controllers.DocumentQuotaController;
import com.sciencebot.pos.billing.internal.services.DocumentQuotaService;
import com.sciencebot.pos.config.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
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

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Document quota endpoints (S7, S8): who can read it, who can grant documents, and what a grant must carry. */
@SpringBootTest
class DocumentQuotaControllerSecurityTest {

    private static final String GRANTS = "/api/v1/backoffice/stores/7/billing/document-quota/grants";

    @Autowired
    private WebApplicationContext context;
    @Autowired
    private DocumentQuotaController controller;
    @MockitoBean
    private DocumentQuotaService service;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        when(service.status(anyLong())).thenReturn(quota(0));
        when(service.grant(anyLong(), anyInt(), anyString(), anyString())).thenReturn(quota(60));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @WithMockUser(username = "root", roles = "SUPER_ADMIN")
    void theSuperAdminGrantsDocumentsToTheStoreInThePathAsTheAuthenticatedUser() throws Exception {
        mockMvc.perform(post(GRANTS).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"documents\":60,\"reason\":\"Paquete de 60 pagado\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.extraDocuments").value(60))
                .andExpect(jsonPath("$.remainingDocuments").value(360));

        verify(service).grant(7L, 60, "Paquete de 60 pagado", "root");
    }

    @Test
    @WithMockUser(username = "owner", roles = "ADMINISTRATOR")
    void aStoreAdministratorCannotGrantDocumentsNorReadAnotherStore() throws Exception {
        mockMvc.perform(post(GRANTS).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"documents\":60,\"reason\":\"Me los regalo\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/backoffice/stores/7/billing/document-quota"))
                .andExpect(status().isForbidden());

        verify(service, never()).grant(anyLong(), anyInt(), anyString(), anyString());
        verify(service, never()).status(anyLong());
    }

    @Test
    @WithMockUser(username = "root", roles = "SUPER_ADMIN")
    void aGrantNeedsBetweenOneAndOneHundredThousandDocumentsAndAReason() throws Exception {
        for (String body : List.of("{\"documents\":0,\"reason\":\"x\"}", "{\"documents\":100001,\"reason\":\"x\"}",
                "{\"reason\":\"x\"}", "{\"documents\":10,\"reason\":\"   \"}", "{\"documents\":10}",
                "{\"documents\":10,\"reason\":\"" + "x".repeat(256) + "\"}")) {
            mockMvc.perform(post(GRANTS).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        verify(service, never()).grant(anyLong(), anyInt(), anyString(), anyString());
    }

    @Test
    @WithMockUser(username = "root", roles = "SUPER_ADMIN")
    void theSuperAdminReadsTheQuotaOfTheStoreInThePath() throws Exception {
        mockMvc.perform(get("/api/v1/backoffice/stores/7/billing/document-quota"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.includedDocuments").value(300))
                .andExpect(jsonPath("$.planCode").value("STANDARD"));

        verify(service).status(7L);
    }

    @Test
    @WithMockUser(username = "cashier", roles = "SELLER")
    void aSellerCannotReadTheQuotaScreen() throws Exception {
        mockMvc.perform(get("/api/v1/billing/document-quota")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "owner", roles = "ADMINISTRATOR")
    void theStoreReadsItsOwnQuotaFromTheRequestContext() {
        TenantContext.setStoreId(42L);

        assertEquals(300, controller.getMine().getBody().includedDocuments());
        verify(service).status(42L);
        TenantContext.clear();
        assertThrows(IllegalStateException.class, () -> controller.getMine());
    }

    private static DocumentQuotaDto quota(int extra) {
        return new DocumentQuotaDto(7L, "STANDARD", true, false, 300, extra, 0, 300 + extra, null, null, List.of());
    }
}
