package com.sciencebot.pos.billing;

import com.sciencebot.pos.billing.dto.BillingActivationStatus;
import com.sciencebot.pos.billing.dto.BillingEnvironment;
import com.sciencebot.pos.billing.dto.CreateCreditNoteRequest;
import com.sciencebot.pos.billing.internal.adapters.alegra.AlegraInvoiceClient;
import com.sciencebot.pos.billing.internal.adapters.alegra.AlegraNoteClient;
import com.sciencebot.pos.billing.internal.adapters.dto.CreditNoteResult;
import com.sciencebot.pos.billing.internal.adapters.dto.BillingDocumentContext;
import com.sciencebot.pos.billing.internal.entities.ElectronicInvoice;
import com.sciencebot.pos.billing.internal.repositories.ElectronicInvoiceRepository;
import com.sciencebot.pos.billing.internal.adapters.dto.CustomerBillingData;
import com.sciencebot.pos.billing.internal.adapters.dto.InvoiceItemData;
import com.sciencebot.pos.billing.internal.adapters.dto.InvoiceRequest;
import com.sciencebot.pos.billing.internal.adapters.dto.InvoiceResult;
import com.sciencebot.pos.billing.internal.entities.NumberingRange;
import com.sciencebot.pos.billing.internal.entities.StoreBillingConfig;
import com.sciencebot.pos.billing.internal.repositories.DocumentNumberAllocationRepository;
import com.sciencebot.pos.billing.internal.repositories.NumberingRangeRepository;
import com.sciencebot.pos.billing.internal.repositories.StoreBillingConfigRepository;
import com.sciencebot.pos.config.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Sandbox probe: does Alegra accept an invoice whose {@code payments} lists more than one method (cash + transfer)?
 * Same guards as {@link AlegraSandboxInvoiceE2ETest}: it only runs with {@code ALEGRA_API_TOKEN_SANDBOX} (never in CI).
 */
@EnabledIfEnvironmentVariable(named = "ALEGRA_API_TOKEN_SANDBOX", matches = ".+")
@SpringBootTest(properties = {"billing.provider=alegra", "alegra.token.sandbox=${ALEGRA_API_TOKEN_SANDBOX}"})
class AlegraSandboxSplitPaymentE2ETest {

    @Autowired private AlegraInvoiceClient invoiceClient;
    @Autowired private AlegraNoteClient noteClient;
    @Autowired private ElectronicInvoiceRepository invoiceRepository;
    @Autowired private StoreBillingConfigRepository configRepository;
    @Autowired private NumberingRangeRepository rangeRepository;
    @Autowired private DocumentNumberAllocationRepository allocationRepository;

    private final Long storeId = 900_000L + (System.nanoTime() % 1_000_000L);

    @AfterEach
    void cleanUp() {
        TenantContext.clear();
        allocationRepository.deleteAll(allocationRepository.findAll().stream().filter(a -> a.getStoreId().equals(storeId)).toList());
        invoiceRepository.findAll().stream().filter(i -> storeId.equals(i.getStoreId())).forEach(invoiceRepository::delete);
        rangeRepository.deleteAll(rangeRepository.findAll().stream().filter(r -> r.getStoreId().equals(storeId)).toList());
        configRepository.findById(storeId).ifPresent(configRepository::delete);
    }

    @Test
    void anInvoicePaidWithCashAndATransferIsAcceptedWithBothPaymentsListed() {
        String companyId = System.getenv().getOrDefault("ALEGRA_E2E_COMPANY_ID", "01M6KH7R1QZQK687BNMX5BBXZC");
        StoreBillingConfig config = new StoreBillingConfig();
        config.setStoreId(storeId);
        config.setEnvironment(BillingEnvironment.SANDBOX);
        config.setStatus(BillingActivationStatus.ACTIVE);
        config.assignCompanyId(BillingEnvironment.SANDBOX, companyId);
        configRepository.save(config);
        long first = 991_000_000L + ThreadLocalRandom.current().nextLong(3_000_000L);
        // The DIAN checks the range bounds against the authorized ones (990000000..995000000); the number is random inside it.
        NumberingRange range = new NumberingRange(storeId, BillingEnvironment.SANDBOX, "01", "SETP", "18760000001",
                990_000_000L, 995_000_000L, LocalDate.of(2019, 1, 19), LocalDate.of(2030, 1, 19),
                "fc8eac422eba16e22ffd8c6f94b3f40a6e38162c");
        range.moveNextNumberTo(first);
        rangeRepository.save(range);

        CustomerBillingData customer = new CustomerBillingData("13", "222222222222", "", "2", "ZZ", List.of("R-99-PN"),
                "Consumidor Final", null, null, "consumidorfinal@tienda.com", null, null, "CO", "11001");
        InvoiceItemData item = new InvoiceItemData("REF-PROD", "Producto gravado", new BigDecimal("2"),
                new BigDecimal("8403.36"), new BigDecimal("19"), new BigDecimal("16806.72"), "94", "999", "01",
                BigDecimal.ZERO, false);
        InvoiceRequest request = new InvoiceRequest(System.nanoTime() % 1_000_000L, storeId, null, "E2E-SPLIT-" + first,
                "1", "10", customer, List.of(item), new BigDecimal("20000"), "Prueba E2E pago mixto", null,
                List.of("10", "42"));

        TenantContext.setStoreId(storeId);
        InvoiceResult result = invoiceClient.emitInvoice(request);

        System.out.println("E2E Alegra pago mixto -> status=" + result.status() + " number=" + result.legalInvoiceNumber()
                + " message=" + result.errorMessage());
        assertTrue(result.isSuccess(), "esperaba una factura aceptada y fue " + result.status() + ": " + result.errorMessage());
        assertNotNull(result.cufe());

        // The accepted document must keep both means of payment (DIAN PaymentMeans), not just not be rejected.
        String xml = new String(invoiceClient.downloadInvoiceXML(result.providerDocumentId()),
                java.nio.charset.StandardCharsets.UTF_8);
        java.util.regex.Matcher means = java.util.regex.Pattern
                .compile("<cbc:PaymentMeansCode[^>]*>(\\d+)</cbc:PaymentMeansCode>").matcher(xml);
        java.util.List<String> codes = new java.util.ArrayList<>();
        while (means.find()) {
            codes.add(means.group(1));
        }
        System.out.println("E2E Alegra pago mixto XML -> PaymentMeansCode=" + codes);
        assertEquals(java.util.List.of("10", "42"), codes);

        // The credit note on that sale carries both means too (the DIAN note has no amount per means either).
        ElectronicInvoice accepted = ElectronicInvoice.initialize(request.saleId(), storeId);
        accepted.markAsValidated(result.legalInvoiceNumber(), result.cufe(), result.qrCode(), null, java.time.LocalDateTime.now());
        accepted.trackProviderDocument(result.providerDocumentId());
        invoiceRepository.save(accepted);
        long noteFirst = 700_000_000L + ThreadLocalRandom.current().nextLong(80_000_000L);
        rangeRepository.save(new NumberingRange(storeId, BillingEnvironment.SANDBOX, "91", "NC", null, noteFirst, noteFirst + 50, null, null, null));
        CreateCreditNoteRequest.ItemCreditNoteRequest.TaxItemRequest vat = new CreateCreditNoteRequest.ItemCreditNoteRequest.TaxItemRequest("01", "19.00");
        CreateCreditNoteRequest credit = new CreateCreditNoteRequest("NC-SPLIT-" + first, "2", null, result.legalInvoiceNumber(), null,
                "Anulacion de prueba pago mixto",
                List.of(new CreateCreditNoteRequest.PaymentDetailRequest("1", "10", "pago-1", "12000.00"),
                        new CreateCreditNoteRequest.PaymentDetailRequest("1", "42", "pago-2", "8000.00")), null,
                List.of(new CreateCreditNoteRequest.ItemCreditNoteRequest("REF-PROD", "Producto gravado", "2.00", "0.00", "8403.36", "94", "999", List.of(vat))));
        CreditNoteResult note = noteClient.emitCreditNote(credit, storeId);
        System.out.println("E2E Alegra nota credito pago mixto -> " + note.status() + " " + note.creditNoteNumber() + " " + note.errorMessage());
        assertTrue(note.isSuccess(), "nota credito: " + note.status() + " " + note.errorMessage());

        String noteXml = new String(noteClient.download("/credit-notes", note.providerDocumentId(),
                new BillingDocumentContext(storeId, BillingEnvironment.SANDBOX, "alegra", companyId), false),
                java.nio.charset.StandardCharsets.UTF_8);
        java.util.regex.Matcher noteMeans = java.util.regex.Pattern
                .compile("<cbc:PaymentMeansCode[^>]*>(\\d+)</cbc:PaymentMeansCode>").matcher(noteXml);
        java.util.List<String> noteCodes = new java.util.ArrayList<>();
        while (noteMeans.find()) {
            noteCodes.add(noteMeans.group(1));
        }
        System.out.println("E2E Alegra nota credito pago mixto XML -> PaymentMeansCode=" + noteCodes);
        assertEquals(java.util.List.of("10", "42"), noteCodes);
    }
}
