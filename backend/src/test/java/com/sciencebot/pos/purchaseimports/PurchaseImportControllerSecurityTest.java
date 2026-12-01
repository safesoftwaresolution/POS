package com.sciencebot.pos.purchaseimports;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Reading an invoice registers a purchase later: only the store administrator may do it. */
@SpringBootTest(properties = "purchase-imports.enabled=true")
class PurchaseImportControllerSecurityTest {

    @Autowired
    private WebApplicationContext context;

    private MockMvc mockMvc;

    @MockitoBean
    private PurchaseImportFacade imports;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    @WithMockUser(roles = "ADMINISTRATOR")
    void administrator_getsAnUncachedDraft() throws Exception {
        when(imports.read(any())).thenReturn(new InvoiceDraftDto("Central", null, "A1", null, null, null, null,
                null, null, List.of(), List.of(), List.of("abc"), "token"));

        mockMvc.perform(multipart("/api/v1/purchase-imports/read").file(photo()))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.supplierName").value("Central"));
    }

    @Test
    @WithMockUser(roles = "SUPERVISOR")
    void supervisor_isForbidden() throws Exception {
        mockMvc.perform(multipart("/api/v1/purchase-imports/read").file(photo()))
                .andExpect(status().isForbidden());
        verify(imports, never()).read(any());
    }

    @Test
    @WithMockUser(roles = "SUPERVISOR")
    void supervisor_cannotAskForMatches() throws Exception {
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/api/v1/purchase-imports/match")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        verify(imports, never()).match(any());
    }

    @Test
    @WithMockUser(roles = "SUPERVISOR")
    void supervisor_cannotAskForCosts() throws Exception {
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/api/v1/purchase-imports/costs")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        verify(imports, never()).previewCosts(any());
    }

    @Test
    @WithMockUser(roles = "ADMINISTRATOR")
    void aCostRuleThatIsMissingOrMisspelled_isRejectedInsteadOfBecomingFalse() throws Exception {
        for (String body : new String[] {"{}", "{\"costIncludesTaxes\":true}", "{\"costIncludesTax\":null}"}) {
            mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                            .put("/api/v1/purchase-imports/settings")
                            .contentType(org.springframework.http.MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        verify(imports, never()).saveSettings(any());
    }

    @Test
    @WithMockUser(roles = "ADMINISTRATOR")
    void confirmingWithoutAnIdempotencyKey_isABadRequest() throws Exception {
        mockMvc.perform(multipart("/api/v1/purchase-imports/confirm")
                        .file(new MockMultipartFile("invoice", "", "application/json", "{}".getBytes()))
                        .file(photo()))
                .andExpect(status().isBadRequest());
        verify(imports, never()).confirm(any(), any(), any());
    }

    @Test
    @WithMockUser(roles = "SELLER")
    void seller_isForbidden() throws Exception {
        mockMvc.perform(multipart("/api/v1/purchase-imports/read").file(photo()))
                .andExpect(status().isForbidden());
        verify(imports, never()).read(any());
    }

    private static MockMultipartFile photo() {
        return new MockMultipartFile("photos", "factura.jpg", "image/jpeg", new byte[] {1});
    }
}
