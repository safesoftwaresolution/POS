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
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Confirming and the cost rule are the store administrator's alone. */
@SpringBootTest(properties = "purchase-imports.enabled=true")
class PurchaseImportWriteAccessTest {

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
