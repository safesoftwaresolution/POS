package com.sciencebot.pos.purchaseimports;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Confirming and the cost rule are the administrator's; the evidence stays readable with reading turned off. */
class PurchaseInvoiceAccessTest {

    @SpringBootTest(properties = "purchase-imports.enabled=true")
    static class WritesTest {
        @Autowired
        private WebApplicationContext context;
        @MockitoBean
        private PurchaseImportFacade imports;
        private MockMvc mockMvc;

        @BeforeEach
        void setUp() {
            mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        }

        @Test
        @WithMockUser(roles = "SUPERVISOR")
        void supervisor_cannotConfirmOrChangeTheCostRule() throws Exception {
            mockMvc.perform(multipart("/api/v1/purchase-imports/confirm")
                            .file(new MockMultipartFile("invoice", "", "application/json", "{}".getBytes()))
                            .file(new MockMultipartFile("photos", "a.jpg", "image/jpeg", new byte[] {1}))
                            .header("Idempotency-Key", "k"))
                    .andExpect(status().isForbidden());
            mockMvc.perform(put("/api/v1/purchase-imports/settings").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"costIncludesTax\":false}"))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/v1/purchase-imports/settings")).andExpect(status().isForbidden());
            verifyNoInteractions(imports);
        }
    }

    @SpringBootTest
    static class EvidenceTest {
        @Autowired
        private WebApplicationContext context;
        @MockitoBean
        private PurchaseInvoiceAuditFacade audits;
        private MockMvc mockMvc;

        @BeforeEach
        void setUp() {
            mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        }

        @Test
        @WithMockUser(roles = "ADMINISTRATOR")
        void administrator_downloadsAPhotoEvenWithReadingDisabled() throws Exception {
            when(audits.loadPhoto(5L, 0)).thenReturn(
                    new PurchaseInvoiceAuditFacade.PhotoContent(new byte[] {7}, "image/png"));

            fetch().andExpect(status().isOk())
                    .andExpect(content().bytes(new byte[] {7}))
                    .andExpect(header().string("Content-Type", "image/png"))
                    .andExpect(header().string("Cache-Control", "no-store"))
                    .andExpect(header().string("X-Content-Type-Options", "nosniff"));
        }

        @Test
        @WithMockUser(roles = "SUPERVISOR")
        void supervisor_cannotSeeTheEvidence() throws Exception {
            fetch().andExpect(status().isForbidden());
            mockMvc.perform(get("/api/v1/purchase-invoices/5")).andExpect(status().isForbidden());
            mockMvc.perform(get("/api/v1/purchase-invoices")).andExpect(status().isForbidden());
            verifyNoInteractions(audits);
        }

        @Test
        void anonymous_cannotSeeTheEvidence() throws Exception {
            fetch().andExpect(status().is4xxClientError());
            verifyNoInteractions(audits);
        }

        private ResultActions fetch() throws Exception {
            return mockMvc.perform(get("/api/v1/purchase-invoices/5/photos/0"));
        }
    }
}
