package com.sciencebot.pos.purchaseimports;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.purchaseimports.internal.ports.InvoiceReader;
import com.sciencebot.pos.stores.StoreDto;
import com.sciencebot.pos.stores.StoreFacade;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.AfterEach;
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

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Reading invoices needs the server switch and, per store, the platform administrator's activation. */

@SpringBootTest(properties = "purchase-imports.enabled=true")
class InvoiceReadingAccessTest {

    private static final AtomicLong STORES = new AtomicLong(73_000);
    @Autowired
    private WebApplicationContext context;
    @Autowired
    private InvoiceReadingAccessFacade access;
    @Autowired
    private PurchaseImportFacade imports;
    @MockitoBean
    private StoreFacade stores;
    @MockitoBean
    private InvoiceReader reader;

    private MockMvc mockMvc;
    private long store;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        store = STORES.incrementAndGet();
        when(stores.getById(any())).thenReturn(mock(StoreDto.class));
        TenantContext.setStoreId(store);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void everyStoreStartsWithoutIt_andEveryOperationIsRefused() {
        assertThat(access.get(store)).isEqualTo(new InvoiceReadingAccessDto(false, true));

        assertThatThrownBy(() -> imports.read(photos())).isInstanceOf(InvoiceReadingDisabledException.class);
        assertThatThrownBy(() -> imports.match(new MatchInvoiceCommand(null, null, null, null, List.of())))
                .isInstanceOf(InvoiceReadingDisabledException.class);
        assertThatThrownBy(() -> imports.confirm(null, photos(), "key"))
                .isInstanceOf(InvoiceReadingDisabledException.class);
        assertThatThrownBy(() -> imports.getSettings()).isInstanceOf(InvoiceReadingDisabledException.class);
        assertThatThrownBy(() -> imports.previewCosts(new InvoiceCostsCommand(true, null, List.of())))
                .isInstanceOf(InvoiceReadingDisabledException.class);
        assertThatThrownBy(() -> imports.saveSettings(new PurchaseImportSettingsDto(false)))
                .isInstanceOf(InvoiceReadingDisabledException.class);
        verify(reader, never()).read(any());
    }

    @Test
    void enablingOneStoreDoesNotEnableAnother() {
        access.set(store, true);

        assertThat(imports.getSettings().costIncludesTax()).isTrue();
        TenantContext.setStoreId(STORES.incrementAndGet());
        assertThatThrownBy(() -> imports.getSettings()).isInstanceOf(InvoiceReadingDisabledException.class);
        assertThatThrownBy(() -> imports.previewCosts(new InvoiceCostsCommand(true, null, List.of())))
                .isInstanceOf(InvoiceReadingDisabledException.class);
    }

    @Test
    void theTwoSettingsDoNotOverwriteEachOther() {
        access.set(store, true);
        imports.saveSettings(new PurchaseImportSettingsDto(false));
        access.set(store, false);
        access.set(store, true);

        assertThat(access.get(store).enabled()).isTrue();
        assertThat(imports.getSettings().costIncludesTax()).isFalse();
    }

    @Test
    void anUnknownStoreCannotBeEnabled() {
        when(stores.getById(999_999L)).thenThrow(new EntityNotFoundException("Local no encontrado"));

        assertThatThrownBy(() -> access.set(999_999L, true)).isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    @WithMockUser(roles = "ADMINISTRATOR")
    void theStoreAdministratorGetsAClearRefusal_andCannotEnableIt() throws Exception {
        mockMvc.perform(multipart("/api/v1/purchase-imports/read")
                        .file(new MockMultipartFile("photos", "a.jpg", "image/jpeg", new byte[] {1})))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("La lectura de facturas no está activada para tu tienda."));
        mockMvc.perform(put(url()).contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get(url())).andExpect(status().isForbidden());
        assertThat(access.get(store).enabled()).isFalse();
    }

    @Test
    @WithMockUser(roles = "SUPER_ADMIN")
    void thePlatformAdministratorEnablesAStore() throws Exception {
        TenantContext.clear();

        mockMvc.perform(put(url()).contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.serverEnabled").value(true));
        mockMvc.perform(get(url())).andExpect(jsonPath("$.enabled").value(true));
    }

    @Test
    @WithMockUser(roles = "SUPER_ADMIN")
    void aMissingOrMisspelledValueChangesNothing() throws Exception {
        access.set(store, true);

        for (String body : new String[] {"{}", "{\"enable\":false}", "{\"enabled\":null}"}) {
            mockMvc.perform(put(url()).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }

        assertThat(access.get(store).enabled()).isTrue();
    }

    private String url() {
        return "/api/v1/backoffice/stores/" + store + "/invoice-reading";
    }

    private static List<InvoicePhoto> photos() {
        return List.of(new InvoicePhoto(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1}));
    }
}
