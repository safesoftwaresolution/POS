package com.sciencebot.pos.purchaseimports;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The evidence is the store administrator's, and stays readable with reading turned off. */
@SpringBootTest
class PurchaseInvoiceAccessTest {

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
