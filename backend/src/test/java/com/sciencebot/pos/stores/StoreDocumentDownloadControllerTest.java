package com.sciencebot.pos.stores;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
class StoreDocumentDownloadControllerTest {

    private static final String FILE = "/api/v1/backoffice/stores/3/documents/10/file";

    @Autowired MockMvc mvc;
    @MockitoBean StoreFacade stores;

    @Test
    @WithMockUser(roles = "SUPER_ADMIN")
    void superAdminDownloadsTheFileWithoutCaching() throws Exception {
        when(stores.getDocumentFile(3L, 10L))
                .thenReturn(new StoreDocumentFile(new byte[] {4, 2}, "application/pdf", "rut-10.pdf"));

        mvc.perform(get(FILE))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andExpect(content().bytes(new byte[] {4, 2}))
                .andExpect(header().string("Cache-Control", "no-store, private"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"rut-10.pdf\""));
    }

    @Test
    @WithMockUser(roles = "ADMINISTRATOR")
    void theStoreAdministratorCannotDownloadIt() throws Exception {
        mvc.perform(get(FILE)).andExpect(status().isForbidden());
        verifyNoInteractions(stores);
    }

    @Test
    @WithMockUser(roles = "SELLER")
    void aSellerCannotDownloadIt() throws Exception {
        mvc.perform(get(FILE)).andExpect(status().isForbidden());
        verifyNoInteractions(stores);
    }
}
