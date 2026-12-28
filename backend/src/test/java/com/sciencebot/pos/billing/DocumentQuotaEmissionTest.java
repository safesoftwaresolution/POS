package com.sciencebot.pos.billing;

import com.sciencebot.pos.billing.dto.BillingEnvironment;
import com.sciencebot.pos.billing.dto.DocumentQuotaDto;
import com.sciencebot.pos.billing.dto.ElectronicInvoiceDto;
import com.sciencebot.pos.billing.dto.ElectronicInvoiceStatus;
import com.sciencebot.pos.billing.exception.BillingNotEnabledException;
import com.sciencebot.pos.billing.internal.adapters.dto.InvoiceRequest;
import com.sciencebot.pos.billing.internal.adapters.dto.InvoiceResult;
import com.sciencebot.pos.billing.internal.adapters.mock.MockBillingAdapter;
import com.sciencebot.pos.billing.internal.entities.BillingDocumentQuota;
import com.sciencebot.pos.billing.internal.entities.ElectronicInvoice;
import com.sciencebot.pos.billing.internal.mappers.BillingCanonicalMapper;
import com.sciencebot.pos.billing.internal.repositories.BillingDocumentQuotaGrantRepository;
import com.sciencebot.pos.billing.internal.repositories.BillingDocumentQuotaRepository;
import com.sciencebot.pos.billing.internal.repositories.ElectronicInvoiceRepository;
import com.sciencebot.pos.billing.internal.services.DocumentQuotaService;
import com.sciencebot.pos.billing.internal.services.InvoiceService;
import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.sales.SaleDto;
import com.sciencebot.pos.sales.SaleFacade;
import com.sciencebot.pos.stores.PlanDto;
import com.sciencebot.pos.stores.StoreDto;
import com.sciencebot.pos.stores.StoreFacade;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

/**
 * Yearly document quota of the plan at emission time (S1-S5): real database, real threads, no test transaction.
 * Invoices are created already pinned to PRODUCTION, as the Alegra path pins them, so the mock provider emits them.
 */
@SpringBootTest(properties = "billing.provider=mock")
class DocumentQuotaEmissionTest {

    private static final AtomicLong IDS = new AtomicLong(7_000_000L + (System.nanoTime() % 1_000_000L) * 10);

    @Autowired
    private InvoiceService invoiceService;
    @Autowired
    private DocumentQuotaService documentQuota;
    @Autowired
    private ElectronicInvoiceRepository invoices;
    @Autowired
    private BillingDocumentQuotaRepository quotas;
    @Autowired
    private BillingDocumentQuotaGrantRepository grants;
    @MockitoSpyBean
    private MockBillingAdapter provider;
    @MockitoBean
    private BillingCanonicalMapper canonicalMapper;
    @MockitoBean
    private SaleFacade saleFacade;
    @MockitoBean
    private StoreFacade storeFacade;

    private Long storeId;
    private final List<Long> saleIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        storeId = IDS.incrementAndGet();
        when(canonicalMapper.toInvoiceRequest(any())).thenReturn(mock(InvoiceRequest.class));
        when(saleFacade.getById(anyLong())).thenAnswer(inv -> Optional.of(sale(inv.getArgument(0))));
        when(saleFacade.restrictedSellerId()).thenReturn(Optional.empty());
        when(storeFacade.getBusinessId(anyLong())).thenReturn(null);
    }

    @AfterEach
    void cleanUp() {
        TenantContext.clear();
        saleIds.forEach(id -> invoices.findBySaleId(id).ifPresent(invoices::delete));
        grants.deleteAll(grants.findAll().stream().filter(g -> storeId.equals(g.getPlanStoreId())).toList());
        quotas.findById(storeId).ifPresent(quotas::delete);
    }

    @Test
    void theInvoiceAfterTheLastIncludedDocumentIsNotSentAndIsNotRetriedOnItsOwn() {
        planWith(true, 2);

        assertEquals("VALIDATED", emit(newProductionInvoice()).status());
        assertEquals("VALIDATED", emit(newProductionInvoice()).status());
        Long third = newProductionInvoice();
        ElectronicInvoiceDto blocked = emit(third);

        assertEquals("ERROR", blocked.status());
        verify(provider, times(2)).emitInvoice(any());
        ElectronicInvoice stored = invoices.findBySaleId(third).orElseThrow();
        assertEquals(ElectronicInvoiceStatus.ERROR, stored.getStatus());
        assertTrue(stored.getErrorMessage().startsWith("Se agotaron los documentos electrónicos del plan"),
                stored.getErrorMessage());
        assertTrue(stored.getErrorMessage().contains("2 de 2 usados"), stored.getErrorMessage());
        assertNull(stored.getNextRetryAt(), "a blocked invoice is not retried on its own");
        assertNull(stored.getProcessingStartedAt());
        assertNull(stored.getQuotaCountedAt());
        DocumentQuotaDto status = documentQuota.status(storeId);
        assertEquals(2, status.usedDocuments());
        assertEquals(0, status.remainingDocuments());
        assertTrue(status.exhausted());
    }

    @Test
    void parallelEmissionsOfDifferentSalesNeverTakeMoreThanTheQuota() throws Exception {
        planWith(true, 3);
        int threads = 10;
        List<Long> sales = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            sales.add(newProductionInvoice());
        }
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<ElectronicInvoiceDto>> futures = new ArrayList<>();
        for (Long saleId : sales) {
            futures.add(pool.submit(() -> {
                TenantContext.setStoreId(storeId);
                try {
                    start.await();
                    return invoiceService.processElectronicInvoice(sale(saleId));
                } finally {
                    TenantContext.clear();
                }
            }));
        }
        start.countDown();
        int validated = 0;
        int blocked = 0;
        for (Future<ElectronicInvoiceDto> future : futures) {
            String status = future.get().status();
            if ("VALIDATED".equals(status)) validated++;
            if ("ERROR".equals(status)) blocked++;
        }
        pool.shutdown();

        assertEquals(3, validated);
        assertEquals(7, blocked);
        verify(provider, times(3)).emitInvoice(any());
        assertEquals(3, documentQuota.status(storeId).usedDocuments());
    }

    /**
     * The race without threads: with no pool row, the invoice that creates it anchors the year at its own time, which
     * can be later than the time of an invoice that started earlier and waited for the lock.
     */
    @Test
    void anInvoiceThatStartedBeforeThePoolWasAnchoredStillCounts() {
        planWith(true, 1);
        LocalDateTime anchor = LocalDateTime.now().plusMinutes(1).withNano(0);
        documentQuota.startQuotaYear(storeId, anchor);

        assertEquals("VALIDATED", emit(newProductionInvoice()).status());
        assertEquals("ERROR", emit(newProductionInvoice()).status());
        assertEquals(1, documentQuota.status(storeId).usedDocuments());
    }

    @Test
    void extraDocumentsLetAManualRetryEmitTheBlockedInvoice() {
        planWith(true, 1);
        emit(newProductionInvoice());
        Long blocked = newProductionInvoice();
        assertEquals("ERROR", emit(blocked).status());

        DocumentQuotaDto granted = documentQuota.grant(storeId, 1, "  Paquete pagado  ", "superadmin");
        TenantContext.setStoreId(storeId);
        ElectronicInvoiceDto retried = invoiceService.retryInvoice(blocked);

        assertEquals(1, granted.extraDocuments());
        assertEquals(1, granted.remainingDocuments());
        assertEquals("Paquete pagado", granted.grants().get(0).reason());
        assertEquals("superadmin", granted.grants().get(0).grantedBy());
        assertEquals("VALIDATED", retried.status());
        assertEquals(2, documentQuota.status(storeId).usedDocuments());
    }

    @Test
    void aRejectedInvoiceGivesItsDocumentBack() {
        planWith(true, 1);
        doReturn(InvoiceResult.rejected("NIT inválido")).when(provider).emitInvoice(any());
        assertEquals("REJECTED", emit(newProductionInvoice()).status());
        doCallRealMethod().when(provider).emitInvoice(any());

        assertEquals("VALIDATED", emit(newProductionInvoice()).status());
        assertEquals(1, documentQuota.status(storeId).usedDocuments());
    }

    @Test
    void anInvoiceThatNeverReachedTheProviderGivesItsDocumentBack() {
        planWith(true, 1);
        doThrow(new BillingNotEnabledException("Sin empresa en el proveedor")).when(provider).emitInvoice(any());
        Long unsent = newProductionInvoice();
        assertEquals("ERROR", emit(unsent).status());
        assertNull(invoices.findBySaleId(unsent).orElseThrow().getQuotaCountedAt());
        assertEquals(0, documentQuota.status(storeId).usedDocuments());

        doCallRealMethod().when(provider).emitInvoice(any());
        assertEquals("VALIDATED", emit(newProductionInvoice()).status());
    }

    @Test
    void aDocumentTakenByAnAttemptThatReachedTheProviderIsKeptWhenTheRetryCannotBeSent() {
        planWith(true, 1);
        doReturn(InvoiceResult.error("Tiempo de espera agotado")).when(provider).emitInvoice(any());
        Long sent = newProductionInvoice();
        assertEquals("ERROR", emit(sent).status());

        doThrow(new BillingNotEnabledException("La facturación no está activa")).when(provider).emitInvoice(any());
        TenantContext.setStoreId(storeId);
        assertEquals("ERROR", invoiceService.retryInvoice(sent).status());

        assertEquals(1, documentQuota.status(storeId).usedDocuments());
    }

    @Test
    void anUnsentInvoiceStampedAtTheAnchorAlsoGivesItsDocumentBack() {
        planWith(true, 1);
        quotas.saveAndFlush(BillingDocumentQuota.anchoredAt(storeId, LocalDateTime.now().plusMinutes(1).withNano(0)));
        doThrow(new BillingNotEnabledException("Sin empresa en el proveedor")).when(provider).emitInvoice(any());
        Long unsent = newProductionInvoice();

        assertEquals("ERROR", emit(unsent).status());

        assertNull(invoices.findBySaleId(unsent).orElseThrow().getQuotaCountedAt());
        assertEquals(0, documentQuota.status(storeId).usedDocuments());
    }

    @Test
    void aPlanWithoutElectronicInvoicingCannotEmit() {
        planWith(false, 300);

        ElectronicInvoiceDto blocked = emit(newProductionInvoice());

        assertEquals("ERROR", blocked.status());
        assertEquals("El plan del local no incluye facturación electrónica. Cambia de plan o pide documentos a la "
                + "plataforma y vuelve a intentar la factura.", blocked.errorMessage());
        verify(provider, never()).emitInvoice(any());
        assertEquals(0, documentQuota.status(storeId).includedDocuments());
        assertTrue(documentQuota.status(storeId).invoicingNotIncluded());
    }

    @Test
    void aPlanWithoutInvoicingThatUsedUpItsExtraDocumentsIsToldTheyRanOut() {
        planWith(false, null);
        documentQuota.startQuotaYear(storeId, LocalDateTime.now().minusDays(1));
        documentQuota.grant(storeId, 1, "Paquete pagado", "superadmin");
        assertEquals("VALIDATED", emit(newProductionInvoice()).status());

        ElectronicInvoiceDto blocked = emit(newProductionInvoice());

        assertTrue(blocked.errorMessage().startsWith("Se agotaron los documentos electrónicos del plan"), blocked.errorMessage());
        assertFalse(documentQuota.status(storeId).invoicingNotIncluded());
    }

    @Test
    void aPlanWithInvoicingAndNoNumberOfDocumentsHasNoLimitButStillCountsUsage() {
        planWith(true, null);

        for (int i = 0; i < 3; i++) {
            assertEquals("VALIDATED", emit(newProductionInvoice()).status());
        }
        DocumentQuotaDto status = documentQuota.status(storeId);
        assertTrue(status.unlimited());
        assertNull(status.remainingDocuments());
        assertFalse(status.exhausted());
        assertThrows(IllegalStateException.class, () -> documentQuota.grant(storeId, 10, "Paquete", "superadmin"));
    }

    @Test
    void sandboxInvoicesNeitherCountNorGetBlocked() {
        planWith(false, null);
        Long saleId = newInvoice(BillingEnvironment.SANDBOX);

        assertEquals("VALIDATED", emit(saleId).status());
        assertNull(invoices.findBySaleId(saleId).orElseThrow().getQuotaCountedAt());
    }

    @Test
    void documentsOfThePreviousQuotaYearDoNotCount() {
        planWith(true, 1);
        LocalDateTime anchor = LocalDateTime.now().minusYears(1).minusDays(10).withNano(0);
        quotas.saveAndFlush(BillingDocumentQuota.anchoredAt(storeId, anchor));
        Long lastYear = newProductionInvoice();
        ElectronicInvoice old = invoices.findBySaleId(lastYear).orElseThrow();
        old.countAgainstQuota(anchor.plusDays(1));
        invoices.saveAndFlush(old);

        assertEquals("VALIDATED", emit(newProductionInvoice()).status());
        DocumentQuotaDto status = documentQuota.status(storeId);
        assertEquals(anchor.plusYears(1), status.periodStart());
        assertEquals(1, status.usedDocuments());
    }

    @Test
    void startingTheQuotaYearTwiceKeepsTheFirstDate() {
        planWith(true, 300);
        LocalDateTime first = LocalDateTime.now().minusMonths(3).withNano(0);

        documentQuota.startQuotaYear(storeId, first);
        documentQuota.startQuotaYear(storeId, LocalDateTime.now());

        assertEquals(first, quotas.findById(storeId).orElseThrow().getPeriodAnchor());
        assertEquals(first, documentQuota.status(storeId).periodStart());
    }

    @Test
    void grantingBeforeInvoicingWasEverActivatedIsRefused() {
        planWith(true, 300);

        IllegalStateException refused = assertThrows(IllegalStateException.class,
                () -> documentQuota.grant(storeId, 10, "Paquete", "superadmin"));
        assertTrue(refused.getMessage().contains("aún no se ha activado"));
        assertNull(documentQuota.status(storeId).periodStart());
    }

    private void planWith(boolean billingIncluded, Integer documents) {
        StoreDto store = mock(StoreDto.class);
        when(store.planCode()).thenReturn("Q" + storeId);
        when(storeFacade.getById(storeId)).thenReturn(store);
        when(storeFacade.listPlans()).thenReturn(List.of(new PlanDto("Q" + storeId, "Plan de prueba", 1, 2,
                BigDecimal.ONE, BigDecimal.TEN, documents, billingIncluded, List.of())));
    }

    private Long newProductionInvoice() {
        return newInvoice(BillingEnvironment.PRODUCTION);
    }

    private Long newInvoice(BillingEnvironment environment) {
        Long saleId = IDS.incrementAndGet();
        saleIds.add(saleId);
        ElectronicInvoice invoice = ElectronicInvoice.initialize(saleId, storeId);
        invoice.assignEnvironmentIfMissing(environment);
        invoices.saveAndFlush(invoice);
        return saleId;
    }

    private ElectronicInvoiceDto emit(Long saleId) {
        return invoiceService.processElectronicInvoice(sale(saleId));
    }

    private SaleDto sale(Long saleId) {
        return new SaleDto(saleId, storeId, null, "FACT-" + saleId, null, "Cliente", BigDecimal.TEN,
                BigDecimal.TEN, BigDecimal.ZERO, "admin", List.of(), "CASH");
    }
}
