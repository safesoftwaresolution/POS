package com.sciencebot.pos.billing;

import com.sciencebot.pos.billing.dto.ElectronicInvoiceDto;
import com.sciencebot.pos.billing.exception.BillingNotEnabledException;
import com.sciencebot.pos.billing.internal.adapters.InvoiceProvider;
import com.sciencebot.pos.billing.internal.adapters.dto.CustomerBillingData;
import com.sciencebot.pos.billing.internal.adapters.dto.InvoiceItemData;
import com.sciencebot.pos.billing.internal.adapters.dto.InvoiceRequest;
import com.sciencebot.pos.billing.internal.adapters.dto.BillingDocumentContext;
import com.sciencebot.pos.billing.dto.BillingEnvironment;
import com.sciencebot.pos.billing.internal.adapters.mock.MockBillingAdapter;
import com.sciencebot.pos.billing.internal.entities.ElectronicInvoice;
import com.sciencebot.pos.billing.internal.mappers.BillingCanonicalMapper;
import com.sciencebot.pos.billing.internal.mappers.ElectronicInvoiceMapper;
import com.sciencebot.pos.billing.internal.repositories.ElectronicInvoiceRepository;
import com.sciencebot.pos.billing.internal.repositories.StoreBillingConfigRepository;
import com.sciencebot.pos.billing.internal.services.InvoiceEmissionTransactions;
import com.sciencebot.pos.billing.internal.services.InvoiceServiceImpl;
import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.sales.SaleDto;
import com.sciencebot.pos.sales.SaleFacade;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class InvoiceServiceImplTest {
    private static final BillingDocumentContext CONTEXT =
            new BillingDocumentContext(1L, BillingEnvironment.SANDBOX, "alegra", "original-company");

    @Mock
    private ElectronicInvoiceRepository repository;

    @Mock
    private BillingCanonicalMapper canonicalMapper;

    @Mock
    private ElectronicInvoiceMapper invoiceMapper;

    @Mock
    private SaleFacade saleFacade;

    @Mock
    private InvoiceProvider customProvider;

    @Mock
    private StoreBillingConfigRepository configRepository;

    private MockBillingAdapter mockAdapter;
    private InvoiceServiceImpl invoiceService;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        TenantContext.setStoreId(1L);
        mockAdapter = new MockBillingAdapter();

        when(customProvider.getProviderName()).thenReturn("alegra");
        doAnswer(i -> customProvider.emitInvoice(i.getArgument(0))).when(customProvider).emitInvoice(any(), any());
        doAnswer(i -> customProvider.queryInvoiceByProviderId(i.getArgument(0)))
                .when(customProvider).queryInvoiceByProviderId(any(), any());
        doAnswer(i -> customProvider.downloadInvoicePDFByProviderId(i.getArgument(0)))
                .when(customProvider).downloadInvoicePDFByProviderId(any(), any());
        doAnswer(i -> customProvider.downloadInvoiceXMLByProviderId(i.getArgument(0)))
                .when(customProvider).downloadInvoiceXMLByProviderId(any(), any());
        doAnswer(i -> customProvider.sendInvoiceEmailByProviderId(i.getArgument(0), i.getArgument(1)))
                .when(customProvider).sendInvoiceEmailByProviderId(any(), any(), any());

        invoiceService = new InvoiceServiceImpl(
                repository,
                canonicalMapper,
                invoiceMapper,
                saleFacade,
                new InvoiceEmissionTransactions(repository, invoiceMapper, configRepository, ownSources(), Duration.ofMinutes(5), org.mockito.Mockito.mock(com.sciencebot.pos.sales.SaleFacade.class)),
                List.of(mockAdapter, customProvider)
        );
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void historicalDocumentWithoutCompanySnapshotIsRefusedInsteadOfUsingCurrentConfiguration() {
        ReflectionTestUtils.setField(invoiceService, "activeProviderName", "alegra");
        ElectronicInvoice legacy = ElectronicInvoice.initialize(1L, 1L);
        legacy.assignEnvironmentIfMissing(BillingEnvironment.SANDBOX);
        legacy.markAsValidated("SETP1", "cufe", "qr", null, LocalDateTime.now());
        legacy.trackProviderDocument("legacy-1");
        when(repository.findBySaleIdAndStoreId(1L, 1L)).thenReturn(Optional.of(legacy));

        assertThrows(BillingNotEnabledException.class, () -> invoiceService.downloadInvoicePDF(1L));
        verify(customProvider, never()).downloadInvoicePDFByProviderId(any(), any());
    }

    @Test
    void processElectronicInvoice_WithMockProvider_Success() {
        ReflectionTestUtils.setField(invoiceService, "activeProviderName", "mock");

        SaleDto saleDto = new SaleDto(1L, "FACT-000001", null, "Cliente General", BigDecimal.valueOf(50.0), BigDecimal.valueOf(50.0), BigDecimal.ZERO, "admin", List.of(), "CASH");
        ElectronicInvoice pendingEntity = ElectronicInvoice.initialize(1L, 1L);
        pendingEntity.setId(10L);

        when(repository.findBySaleIdForUpdate(1L)).thenReturn(Optional.of(pendingEntity));
        when(repository.save(any(ElectronicInvoice.class))).thenAnswer(invocation -> invocation.getArgument(0));

        CustomerBillingData customerData = new CustomerBillingData("222222222222", "", "Consumidor Final", "a@a.com", 13, 21, null);
        InvoiceItemData itemData = new InvoiceItemData("REF-PROD", "Producto 1", 1, BigDecimal.valueOf(50.0), BigDecimal.ZERO, BigDecimal.valueOf(50.0));
        InvoiceRequest request = new InvoiceRequest(1L, "FACT-000001", "10", customerData, List.of(itemData), BigDecimal.valueOf(50.0));
        when(canonicalMapper.toInvoiceRequest(saleDto)).thenReturn(request);

        ElectronicInvoiceDto expectedDto = new ElectronicInvoiceDto(10L, 1L, "SETP-MOCK-000001", "mock-cufe", "mock-qr", "VALIDATED", null, "mock-pdf", LocalDateTime.now());
        when(invoiceMapper.toDto(any(ElectronicInvoice.class))).thenReturn(expectedDto);

        ElectronicInvoiceDto result = invoiceService.processElectronicInvoice(saleDto);

        assertNotNull(result);
        assertEquals("VALIDATED", result.status());
        assertEquals("SETP-MOCK-000001", result.legalNumber());
        verify(repository, atLeastOnce()).save(any(ElectronicInvoice.class));
    }

    @Test
    void processElectronicInvoice_AlreadyValidated_DoesNotCallProvider() {
        SaleDto saleDto = new SaleDto(1L, "FACT-000001", null, "Cliente General", BigDecimal.valueOf(50.0), BigDecimal.valueOf(50.0), BigDecimal.ZERO, "admin", List.of(), "CASH");
        ElectronicInvoice validatedEntity = ElectronicInvoice.initialize(1L, 1L);
        validatedEntity.setId(10L);
        validatedEntity.markAsValidated("SETP-001", "cufe", "qr", "pdf", LocalDateTime.now());

        when(repository.findBySaleIdForUpdate(1L)).thenReturn(Optional.of(validatedEntity));
        ElectronicInvoiceDto validatedDto = new ElectronicInvoiceDto(10L, 1L, "SETP-001", "cufe", "qr", "VALIDATED", null, "pdf", LocalDateTime.now());
        when(invoiceMapper.toDto(validatedEntity)).thenReturn(validatedDto);

        ElectronicInvoiceDto result = invoiceService.processElectronicInvoice(saleDto);

        assertNotNull(result);
        assertEquals("VALIDATED", result.status());
        verify(customProvider, never()).emitInvoice(any());
        verify(canonicalMapper, never()).toInvoiceRequest(any());
    }

    @Test
    void retryInvoice_AlreadyValidated_ThrowsException() {
        SaleDto saleDto = new SaleDto(1L, "FACT-000001", null, "Cliente General", BigDecimal.valueOf(50.0), BigDecimal.valueOf(50.0), BigDecimal.ZERO, "admin", List.of(), "CASH");
        when(saleFacade.getById(1L)).thenReturn(Optional.of(saleDto));

        ElectronicInvoice validatedEntity = ElectronicInvoice.initialize(1L, 1L);
        validatedEntity.setId(10L);
        validatedEntity.markAsValidated("SETP-001", "cufe", "qr", "pdf", LocalDateTime.now());
        when(repository.findBySaleIdAndStoreId(1L, 1L)).thenReturn(Optional.of(validatedEntity));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> invoiceService.retryInvoice(1L));

        assertTrue(ex.getMessage().contains("ya está validada"));
    }

    @Test
    void sendInvoiceEmail_Success() {
        ReflectionTestUtils.setField(invoiceService, "activeProviderName", "mock");

        ElectronicInvoice validated = ElectronicInvoice.initialize(1L, 1L);
        validated.assignDocumentContext(new BillingDocumentContext(1L, BillingEnvironment.SANDBOX, "mock", null));
        validated.setId(10L);
        validated.markAsValidated("SETP-001", "cufe", "qr", "pdf", LocalDateTime.now());
        when(repository.findBySaleIdAndStoreId(1L, 1L)).thenReturn(Optional.of(validated));

        assertDoesNotThrow(() -> invoiceService.sendInvoiceEmail(1L, "cliente@correo.com"));
    }

    @Test
    void sendInvoiceEmail_InvoiceNotFound_ThrowsException() {
        when(repository.findBySaleIdAndStoreId(99L, 1L)).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class,
                () -> invoiceService.sendInvoiceEmail(99L, "cliente@correo.com"));
    }

    @Test
    void sendInvoiceEmail_InvoiceNotValidated_ThrowsException() {
        ElectronicInvoice pending = ElectronicInvoice.initialize(1L, 1L);
        pending.setId(10L);
        when(repository.findBySaleIdAndStoreId(1L, 1L)).thenReturn(Optional.of(pending));

        assertThrows(IllegalStateException.class,
                () -> invoiceService.sendInvoiceEmail(1L, "cliente@correo.com"));
    }

    @Test
    void processElectronicInvoice_WithoutStore_RefusesInsteadOfFallingBackToStoreOne() {
        TenantContext.clear();
        SaleDto saleDto = new SaleDto(1L, "FACT-000001", null, "Cliente General", BigDecimal.valueOf(50.0), BigDecimal.valueOf(50.0), BigDecimal.ZERO, "admin", List.of(), "CASH");

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> invoiceService.processElectronicInvoice(saleDto));

        assertTrue(ex.getMessage().contains("sin un local"));
        verify(repository, never()).saveAndFlush(any());
        verify(customProvider, never()).emitInvoice(any());
    }

    @Test
    void unknownProvider_FailsInsteadOfSilentlyUsingMock() {
        ReflectionTestUtils.setField(invoiceService, "activeProviderName", "factsus");
        ElectronicInvoice validated = ElectronicInvoice.initialize(1L, 1L);
        validated.assignDocumentContext(new BillingDocumentContext(1L, BillingEnvironment.SANDBOX, "factsus", null));
        validated.markAsValidated("SETP-001", "cufe", "qr", "pdf", LocalDateTime.now());
        when(repository.findBySaleIdAndStoreId(1L, 1L)).thenReturn(Optional.of(validated));

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> invoiceService.sendInvoiceEmail(1L, "cliente@correo.com"));

        assertTrue(ex.getMessage().contains("factsus"));
    }

    @Test
    void listInvoices_Seller_UsesTheSellerScopedQuery() {
        when(saleFacade.restrictedSellerId()).thenReturn(Optional.of(7L));
        var page = org.springframework.data.domain.PageRequest.of(2, 10, org.springframework.data.domain.Sort.by("createdAt"));
        var unsorted = org.springframework.data.domain.PageRequest.of(2, 10);
        when(repository.findByStoreIdAndSeller(1L, 7L, unsorted)).thenReturn(org.springframework.data.domain.Page.empty());

        invoiceService.listInvoices(page, null);

        verify(repository).findByStoreIdAndSeller(1L, 7L, unsorted);
        verify(repository, never()).findByStoreId(any(), any());
    }

    @Test
    void listInvoices_SellerWithStatus_UsesTheSellerScopedStatusQuery() {
        when(saleFacade.restrictedSellerId()).thenReturn(Optional.of(7L));
        var unsorted = org.springframework.data.domain.PageRequest.of(0, 20);
        when(repository.findByStoreIdAndStatusAndSeller(1L, "VALIDATED", 7L, unsorted))
                .thenReturn(org.springframework.data.domain.Page.empty());

        invoiceService.listInvoices(unsorted, "validated");

        verify(repository).findByStoreIdAndStatusAndSeller(1L, "VALIDATED", 7L, unsorted);
        verify(repository, never()).findByStoreIdAndStatus(any(), any(), any());
    }

    @Test
    void listInvoices_NonSeller_ListsTheWholeStore() {
        var pageable = org.springframework.data.domain.PageRequest.of(0, 20);
        when(repository.findByStoreId(1L, pageable)).thenReturn(org.springframework.data.domain.Page.empty());

        invoiceService.listInvoices(pageable, null);

        verify(repository).findByStoreId(1L, pageable);
        verify(repository, never()).findByStoreIdAndSeller(any(), any(), any());
    }

    @Test
    void downloadInvoicePDF_SellerOnAnotherSellersSale_IsRefused() {
        when(saleFacade.restrictedSellerId()).thenReturn(Optional.of(7L));
        when(saleFacade.getById(5L)).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class, () -> invoiceService.downloadInvoicePDF(5L));
        verify(repository, never()).findBySaleIdAndStoreId(any(), any());
    }

    @Test
    void sendInvoiceEmail_SellerOnAnotherSellersSale_IsRefused() {
        when(saleFacade.restrictedSellerId()).thenReturn(Optional.of(7L));
        when(saleFacade.getById(5L)).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class, () -> invoiceService.sendInvoiceEmail(5L, "a@a.com"));
        verify(repository, never()).findBySaleIdAndStoreId(any(), any());
    }

    @Test
    void downloadInvoicePDF_WithoutStore_IsRefused() {
        TenantContext.clear();

        assertThrows(IllegalStateException.class, () -> invoiceService.downloadInvoicePDF(1L));
        verify(repository, never()).findBySaleId(any());
    }

    @Test
    void downloadInvoicePDF_UsesTheProviderDocumentIdWhenTheInvoiceHasOne() {
        ReflectionTestUtils.setField(invoiceService, "activeProviderName", "alegra");
        ElectronicInvoice validated = ElectronicInvoice.initialize(1L, 1L);
        validated.assignDocumentContext(CONTEXT);
        validated.markAsValidated("SETP-1", "cufe", "qr", null, LocalDateTime.now());
        validated.trackProviderDocument("doc-1");
        when(repository.findBySaleIdAndStoreId(1L, 1L)).thenReturn(Optional.of(validated));
        when(customProvider.downloadInvoicePDFByProviderId("doc-1")).thenReturn(new byte[]{9});

        assertArrayEquals(new byte[]{9}, invoiceService.downloadInvoicePDF(1L));

        verify(customProvider, never()).downloadInvoicePDF(any());
    }

    @Test
    void downloadInvoicePDF_FallsBackToTheLegalNumberWhenThereIsNoProviderDocumentId() {
        ReflectionTestUtils.setField(invoiceService, "activeProviderName", "alegra");
        ElectronicInvoice validated = ElectronicInvoice.initialize(1L, 1L);
        validated.assignDocumentContext(CONTEXT);
        validated.markAsValidated("SETP-1", "cufe", "qr", null, LocalDateTime.now());
        when(repository.findBySaleIdAndStoreId(1L, 1L)).thenReturn(Optional.of(validated));
        when(customProvider.downloadInvoicePDF("SETP-1")).thenReturn(new byte[]{7});

        assertArrayEquals(new byte[]{7}, invoiceService.downloadInvoicePDF(1L));

        verify(customProvider, never()).downloadInvoicePDFByProviderId(any());
    }

    @Test
    void sendInvoiceEmailAndDownloadXml_UseTheProviderDocumentIdWhenThereIsOne() {
        ReflectionTestUtils.setField(invoiceService, "activeProviderName", "alegra");
        ElectronicInvoice validated = ElectronicInvoice.initialize(1L, 1L);
        validated.assignDocumentContext(CONTEXT);
        validated.markAsValidated("SETP-1", "cufe", "qr", null, LocalDateTime.now());
        validated.trackProviderDocument("doc-1");
        when(repository.findBySaleIdAndStoreId(1L, 1L)).thenReturn(Optional.of(validated));
        when(customProvider.sendInvoiceEmailByProviderId("doc-1", "a@b.co")).thenReturn(true);
        when(customProvider.downloadInvoiceXMLByProviderId("doc-1")).thenReturn(new byte[]{5});

        invoiceService.sendInvoiceEmail(1L, "a@b.co");
        assertArrayEquals(new byte[]{5}, invoiceService.downloadInvoiceXML(1L));

        verify(customProvider, never()).sendInvoiceEmail(any(), any());
        verify(customProvider, never()).downloadInvoiceXML(any());
    }

    @Test
    void processElectronicInvoice_StoreWithoutActiveBilling_EndsInErrorWithoutAutomaticRetry() {
        ReflectionTestUtils.setField(invoiceService, "activeProviderName", "alegra");
        SaleDto saleDto = new SaleDto(1L, "FACT-000001", null, "Cliente General", BigDecimal.TEN, BigDecimal.TEN, BigDecimal.ZERO, "admin", List.of(), "CASH");
        ElectronicInvoice invoice = ElectronicInvoice.initialize(1L, 1L);
        invoice.assignDocumentContext(CONTEXT);
        when(repository.findBySaleIdForUpdate(1L)).thenReturn(Optional.of(invoice));
        when(repository.save(any(ElectronicInvoice.class))).thenAnswer(inv -> inv.getArgument(0));
        when(canonicalMapper.toInvoiceRequest(saleDto)).thenReturn(mock(InvoiceRequest.class));
        when(customProvider.emitInvoice(any()))
                .thenThrow(new BillingNotEnabledException("La facturación electrónica del local no está activa"));

        invoiceService.processElectronicInvoice(saleDto);

        assertEquals(com.sciencebot.pos.billing.dto.ElectronicInvoiceStatus.ERROR, invoice.getStatus());
        assertNull(invoice.getNextRetryAt(), "sin facturación activa no se reintenta sola");
        assertEquals("No se emitió la factura electrónica: La facturación electrónica del local no está activa",
                invoice.getErrorMessage());
    }

    @Test
    void getBySaleId_WithoutInvoice_ReturnsEmptyAndCreatesNothing() {
        SaleDto saleDto = new SaleDto(1L, "FACT-000001", null, "Cliente General", BigDecimal.TEN, BigDecimal.TEN, BigDecimal.ZERO, "admin", List.of(), "CASH");
        when(saleFacade.getById(1L)).thenReturn(Optional.of(saleDto));
        when(repository.findBySaleIdAndStoreId(1L, 1L)).thenReturn(Optional.empty());

        assertTrue(invoiceService.getBySaleId(1L).isEmpty());

        verify(repository, never()).save(any(ElectronicInvoice.class));
    }

    @Test
    void getBySaleId_WithInvoice_ReturnsIt() {
        SaleDto saleDto = new SaleDto(1L, "FACT-000001", null, "Cliente General", BigDecimal.TEN, BigDecimal.TEN, BigDecimal.ZERO, "admin", List.of(), "CASH");
        ElectronicInvoice existing = ElectronicInvoice.initialize(1L, 1L);
        ElectronicInvoiceDto dto = new ElectronicInvoiceDto(10L, 1L, null, null, null, "PENDING", null, null, null);
        when(saleFacade.getById(1L)).thenReturn(Optional.of(saleDto));
        when(repository.findBySaleIdAndStoreId(1L, 1L)).thenReturn(Optional.of(existing));
        when(invoiceMapper.toDto(existing)).thenReturn(dto);

        assertEquals(Optional.of(dto), invoiceService.getBySaleId(1L));
    }

    @Test
    void processElectronicInvoice_ProviderFailure_StillSchedulesARetry() {
        ReflectionTestUtils.setField(invoiceService, "activeProviderName", "alegra");
        SaleDto saleDto = new SaleDto(1L, "FACT-000001", null, "Cliente General", BigDecimal.TEN, BigDecimal.TEN, BigDecimal.ZERO, "admin", List.of(), "CASH");
        ElectronicInvoice invoice = ElectronicInvoice.initialize(1L, 1L);
        invoice.assignDocumentContext(CONTEXT);
        when(repository.findBySaleIdForUpdate(1L)).thenReturn(Optional.of(invoice));
        when(repository.save(any(ElectronicInvoice.class))).thenAnswer(inv -> inv.getArgument(0));
        when(canonicalMapper.toInvoiceRequest(saleDto)).thenReturn(mock(InvoiceRequest.class));
        when(customProvider.emitInvoice(any())).thenThrow(new IllegalStateException("timeout"));

        invoiceService.processElectronicInvoice(saleDto);

        assertEquals(com.sciencebot.pos.billing.dto.ElectronicInvoiceStatus.ERROR, invoice.getStatus());
        assertNotNull(invoice.getNextRetryAt());
        assertEquals("No se pudo emitir la factura: timeout", invoice.getErrorMessage());
    }

    @Test
    void processElectronicInvoice_AnnotatesTheEnvironmentOfTheStoreWithTheRealConstructor() {
        ReflectionTestUtils.setField(invoiceService, "activeProviderName", "alegra");
        SaleDto saleDto = new SaleDto(1L, "FACT-000001", null, "Cliente General", BigDecimal.TEN, BigDecimal.TEN, BigDecimal.ZERO, "admin", List.of(), "CASH");
        ElectronicInvoice invoice = ElectronicInvoice.initialize(1L, 1L);
        com.sciencebot.pos.billing.internal.entities.StoreBillingConfig config =
                new com.sciencebot.pos.billing.internal.entities.StoreBillingConfig();
        config.setStoreId(1L);
        config.setEnvironment(com.sciencebot.pos.billing.dto.BillingEnvironment.PRODUCTION);
        when(configRepository.findById(1L)).thenReturn(Optional.of(config));
        when(repository.findBySaleIdForUpdate(1L)).thenReturn(Optional.of(invoice));
        when(repository.save(any(ElectronicInvoice.class))).thenAnswer(inv -> inv.getArgument(0));
        when(canonicalMapper.toInvoiceRequest(saleDto)).thenReturn(mock(InvoiceRequest.class));
        when(customProvider.emitInvoice(any())).thenThrow(new IllegalStateException("timeout"));

        invoiceService.processElectronicInvoice(saleDto);

        assertEquals(com.sciencebot.pos.billing.dto.BillingEnvironment.PRODUCTION, invoice.getEnvironment());
    }

    @Test
    void sendInvoiceEmailAndDownloadXml_KeepUsingTheLegalNumberWithoutAProviderId() {
        ReflectionTestUtils.setField(invoiceService, "activeProviderName", "alegra");
        ElectronicInvoice validated = ElectronicInvoice.initialize(1L, 1L);
        validated.assignDocumentContext(CONTEXT);
        validated.markAsValidated("SETP-1", "cufe", "qr", null, LocalDateTime.now());
        when(repository.findBySaleIdAndStoreId(1L, 1L)).thenReturn(Optional.of(validated));
        when(customProvider.sendInvoiceEmail("SETP-1", "a@b.co")).thenReturn(true);
        when(customProvider.downloadInvoiceXML("SETP-1")).thenReturn(new byte[]{6});

        invoiceService.sendInvoiceEmail(1L, "a@b.co");
        assertArrayEquals(new byte[]{6}, invoiceService.downloadInvoiceXML(1L));

        verify(customProvider, never()).sendInvoiceEmailByProviderId(any(), any());
        verify(customProvider, never()).downloadInvoiceXMLByProviderId(any());
    }

    /** No businesses module: every store invoices with its own company, as before. */
    /** weighed-products.md, decision 5: until KGM is validated with the provider, a sale with weighed lines stays a ticket. */
    @Test
    void aSaleWithWeighedLinesIsNotInvoicedAndReservesNothing() {
        ReflectionTestUtils.setField(invoiceService, "activeProviderName", "alegra");
        com.sciencebot.pos.sales.SaleItemDto meat = new com.sciencebot.pos.sales.SaleItemDto(1L, 5L, "Carne molida", 1350,
                new BigDecimal("28500"), new BigDecimal("38475"), BigDecimal.ZERO, BigDecimal.ZERO,
                com.sciencebot.pos.sales.SaleItemType.PRODUCT, null, null, null, null, 1350, null, true);
        SaleDto saleDto = new SaleDto(1L, "FACT-000001", null, "Cliente General", new BigDecimal("38475"),
                new BigDecimal("38475"), BigDecimal.ZERO, "admin", List.of(meat), "CASH");

        BillingNotEnabledException refused = assertThrows(BillingNotEnabledException.class,
                () -> invoiceService.processElectronicInvoice(saleDto));

        assertEquals("Las ventas con productos por peso todavía no se facturan electrónicamente: quedan como tiquete",
                refused.getMessage());
        verify(repository, never()).findBySaleIdForUpdate(any());
        verify(repository, never()).save(any());
        verify(customProvider, never()).emitInvoice(any());
    }

    @SuppressWarnings("unchecked")
    private static com.sciencebot.pos.billing.internal.services.BillingSourceResolver ownSources() {
        return new com.sciencebot.pos.billing.internal.services.BillingSourceResolver(
                org.mockito.Mockito.mock(org.springframework.beans.factory.ObjectProvider.class));
    }
}
