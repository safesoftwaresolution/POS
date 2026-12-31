package com.sciencebot.pos.billing;

import com.sciencebot.pos.billing.dto.BillingActivationDto;
import com.sciencebot.pos.billing.dto.BillingActivationStatus;
import com.sciencebot.pos.billing.dto.BillingActivationSummaryDto;
import com.sciencebot.pos.billing.dto.BillingEnvironment;
import com.sciencebot.pos.billing.internal.controllers.BillingActivationController;
import com.sciencebot.pos.billing.dto.DocumentQuotaDto;
import com.sciencebot.pos.billing.internal.services.DocumentQuotaService;
import com.sciencebot.pos.billing.internal.services.StoreBillingConfigService;
import com.sciencebot.pos.config.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class BillingActivationControllerTest {

    private static final Long STORE = 5L;

    @Mock
    private StoreBillingConfigService service;

    @Mock
    private Authentication authentication;

    @Mock
    private DocumentQuotaService documentQuota;

    private BillingActivationController controller;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        controller = new BillingActivationController(service, documentQuota,
                new com.sciencebot.pos.billing.internal.services.BillingSourceResolver(
                        org.mockito.Mockito.mock(org.springframework.beans.factory.ObjectProvider.class)));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private static BillingActivationDto dto(BillingActivationStatus status) {
        return new BillingActivationDto(STORE, status, null, BillingEnvironment.SANDBOX, false, false, null, null, false, false, null);
    }

    @Test
    void getStatus_UsesTheStoreOfTheCurrentRequest() {
        TenantContext.setStoreId(STORE);
        when(service.get(STORE)).thenReturn(dto(BillingActivationStatus.NOT_REQUESTED));

        ResponseEntity<BillingActivationDto> response = controller.getStatus();

        assertEquals(BillingActivationStatus.NOT_REQUESTED, response.getBody().status());
    }

    @Test
    void getSummary_ActiveBillingCanInvoiceAndSaysTheEnvironment() {
        TenantContext.setStoreId(STORE);
        when(service.get(STORE)).thenReturn(dto(BillingActivationStatus.ACTIVE));

        BillingActivationSummaryDto summary = controller.getSummary().getBody();

        assertTrue(summary.active());
        assertEquals(BillingEnvironment.SANDBOX, summary.environment());
        assertFalse(summary.documentQuotaExhausted(), "sandbox invoices are not limited by the plan");
        assertNull(summary.documentsRemaining());
        verifyNoInteractions(documentQuota);
    }

    @Test
    void getSummary_InProductionSaysWhenThePlanUsedUpItsDocuments() {
        TenantContext.setStoreId(STORE);
        when(service.get(STORE)).thenReturn(dtoIn(BillingActivationStatus.ACTIVE, BillingEnvironment.PRODUCTION));
        when(documentQuota.status(STORE)).thenReturn(quota(300, 0));

        BillingActivationSummaryDto summary = controller.getSummary().getBody();

        assertTrue(summary.active());
        assertTrue(summary.documentQuotaExhausted());
        assertFalse(summary.invoicingNotIncluded());
        assertEquals(0, summary.documentsRemaining());
    }

    @Test
    void getSummary_InProductionSaysWhenThePlanDoesNotIncludeInvoicing() {
        TenantContext.setStoreId(STORE);
        when(service.get(STORE)).thenReturn(dtoIn(BillingActivationStatus.ACTIVE, BillingEnvironment.PRODUCTION));
        when(documentQuota.status(STORE)).thenReturn(new DocumentQuotaDto(STORE, "BASIC", false, false, 0, 0, 0, 0,
                null, null, java.util.List.of()));

        BillingActivationSummaryDto summary = controller.getSummary().getBody();

        assertTrue(summary.documentQuotaExhausted(), "it still blocks the electronic invoice");
        assertTrue(summary.invoicingNotIncluded());
    }

    @Test
    void getSummary_InProductionWithDocumentsLeftSaysHowMany() {
        TenantContext.setStoreId(STORE);
        when(service.get(STORE)).thenReturn(dtoIn(BillingActivationStatus.ACTIVE, BillingEnvironment.PRODUCTION));
        when(documentQuota.status(STORE)).thenReturn(quota(300, 12));

        BillingActivationSummaryDto summary = controller.getSummary().getBody();

        assertFalse(summary.documentQuotaExhausted());
        assertEquals(12, summary.documentsRemaining());
    }

    @Test
    void getSummary_AnInactiveStoreDoesNotReadTheQuota() {
        TenantContext.setStoreId(STORE);
        when(service.get(STORE)).thenReturn(dtoIn(BillingActivationStatus.IN_SETUP, BillingEnvironment.PRODUCTION));

        BillingActivationSummaryDto summary = controller.getSummary().getBody();

        assertFalse(summary.active());
        assertFalse(summary.documentQuotaExhausted());
        verifyNoInteractions(documentQuota);
    }

    private static BillingActivationDto dtoIn(BillingActivationStatus status, BillingEnvironment environment) {
        return new BillingActivationDto(STORE, status, null, environment, false, false, null, null, false, false, null);
    }

    private static DocumentQuotaDto quota(int included, int remaining) {
        return new DocumentQuotaDto(STORE, "STANDARD", true, false, included, 0, included - remaining, remaining,
                null, null, java.util.List.of());
    }

    @Test
    void getSummary_AnyOtherStatusCannotInvoice() {
        TenantContext.setStoreId(STORE);
        when(service.get(STORE)).thenReturn(dto(BillingActivationStatus.SUSPENDED));

        assertFalse(controller.getSummary().getBody().active());
    }

    @Test
    void getSummary_IsOpenToEveryStoreRoleIncludingSellers() throws NoSuchMethodException {
        var preAuthorize = BillingActivationController.class.getMethod("getSummary")
                .getAnnotation(org.springframework.security.access.prepost.PreAuthorize.class);

        assertEquals("hasAnyRole('ADMINISTRATOR', 'SUPERVISOR', 'SELLER')", preAuthorize.value());
    }

    @Test
    void getStatus_WithoutTenantContextFails() {
        assertThrows(IllegalStateException.class, () -> controller.getStatus());
    }

    @Test
    void requestActivation_PassesTheAuthenticatedUserAsActor() {
        TenantContext.setStoreId(STORE);
        when(authentication.getName()).thenReturn("admin@local.co");
        when(service.requestActivation(STORE, "admin@local.co"))
                .thenReturn(dto(BillingActivationStatus.IN_SETUP));

        ResponseEntity<BillingActivationDto> response = controller.requestActivation(authentication);

        assertEquals(BillingActivationStatus.IN_SETUP, response.getBody().status());
        verify(service).requestActivation(STORE, "admin@local.co");
    }

    @Test
    void requestActivation_UsesTheStoreOfTheSessionAndTheAuthenticatedUser() {
        TenantContext.setStoreId(STORE);
        when(authentication.getName()).thenReturn("admin@local.co");
        when(service.requestActivation(any(), any())).thenReturn(dto(BillingActivationStatus.IN_SETUP));

        controller.requestActivation(authentication);

        verify(service).requestActivation(STORE, "admin@local.co");
    }
}
