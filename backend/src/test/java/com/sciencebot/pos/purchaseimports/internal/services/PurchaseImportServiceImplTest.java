package com.sciencebot.pos.purchaseimports.internal.services;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.purchaseimports.InvoiceDraftDto;
import com.sciencebot.pos.purchaseimports.InvoicePhoto;
import com.sciencebot.pos.purchaseimports.internal.ports.InvoiceReader;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PurchaseImportServiceImplTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final FakeReader reader = new FakeReader();
    private final ImportSettings importSettings = org.mockito.Mockito.mock(ImportSettings.class);
    private final PurchaseImportServiceImpl service = new PurchaseImportServiceImpl(reader,
            org.mockito.Mockito.mock(InvoiceMatcher.class), new ReadingTokens("test-secret"),
            importSettings,
            org.mockito.Mockito.mock(InvoiceConfirmationService.class));

    @BeforeEach
    void selectStore() {
        TenantContext.setStoreId(7L);
        org.mockito.Mockito.when(importSettings.readingEnabled(7L)).thenReturn(true);
    }

    @AfterEach
    void clearStore() {
        TenantContext.clear();
    }

    @Test
    void readsHeaderAndLinesIntoADraft() {
        reader.answer("""
                {"isInvoice":true,"supplierName":"Distribuidora Central","supplierTaxId":"900.123.456-7",
                 "invoiceNumber":"FE-1234","issueDate":"03/11/2026","subtotal":20000,"tax":3800,"discount":0,
                 "total":23800,"pricesIncludeTax":false,
                 "lines":[{"description":"GASEOSA COLA 400 X12","quantity":2,"unit":"und","unitPrice":10000,
                           "lineTotal":20000,"taxRate":19,"discount":null}]}
                """);

        InvoiceDraftDto draft = service.read(List.of(jpeg(1)));

        assertThat(draft.supplierName()).isEqualTo("Distribuidora Central");
        assertThat(draft.supplierTaxId()).isEqualTo("900123456-7");
        assertThat(draft.invoiceNumber()).isEqualTo("FE-1234");
        assertThat(draft.issueDate()).isEqualTo(LocalDate.of(2026, 11, 3));
        assertThat(draft.total()).isEqualByComparingTo("23800");
        assertThat(draft.pricesIncludeTax()).isFalse();
        assertThat(draft.lines()).singleElement().satisfies(line -> {
            assertThat(line.description()).isEqualTo("GASEOSA COLA 400 X12");
            assertThat(line.quantity()).isEqualByComparingTo("2");
            assertThat(line.wholeQuantity()).isTrue();
            assertThat(line.taxRate()).isEqualByComparingTo("19");
            assertThat(line.discount()).isNull();
        });
        assertThat(draft.alerts()).isEmpty();
    }

    @Test
    void keepsADecimalQuantityAndFlagsItInsteadOfRounding() {
        reader.answer(invoiceWithLines("""
                {"description":"QUESO","quantity":2.5,"unit":"kg","unitPrice":10000,"lineTotal":25000}
                """, 25000));

        InvoiceDraftDto draft = service.read(List.of(jpeg(1)));

        assertThat(draft.lines().getFirst().quantity()).isEqualByComparingTo("2.5");
        assertThat(draft.lines().getFirst().wholeQuantity()).isFalse();
        assertThat(draft.alerts()).anySatisfy(alert -> {
            assertThat(alert.field()).isEqualTo("quantity");
            assertThat(alert.line()).isZero();
        });
    }

    @Test
    void doesNotGuessNumbersSentAsText() {
        reader.answer(invoiceWithLines("""
                {"description":"ARROZ","quantity":"1.000","unit":null,"unitPrice":"$ 2.500","lineTotal":-5}
                """, 2500));

        var line = service.read(List.of(jpeg(1))).lines().getFirst();

        assertThat(line.quantity()).isNull();
        assertThat(line.unitPrice()).isNull();
        assertThat(line.lineTotal()).isNull();
        assertThat(line.wholeQuantity()).isFalse();
    }

    @Test
    void flagsLinesAndTotalsThatDoNotAddUp() {
        reader.answer(invoiceWithLines("""
                {"description":"ARROZ","quantity":3,"unitPrice":1000,"lineTotal":9000}
                """, 50000));

        var draft = service.read(List.of(jpeg(1)));

        assertThat(draft.alerts()).extracting(InvoiceDraftDto.Alert::field).contains("lineTotal", "total");
    }

    @Test
    void cleansAndBoundsUntrustedText() {
        reader.answer(invoiceWithLines("""
                {"description":"  ARROZ\\u0000\\n   DIANA %s ","quantity":1,"unitPrice":1,"lineTotal":1},
                {"description":" ","quantity":1,"unitPrice":1,"lineTotal":1}
                """.formatted("X".repeat(500)), 1));

        var lines = service.read(List.of(jpeg(1))).lines();

        assertThat(lines).singleElement().satisfies(line -> {
            assertThat(line.description()).startsWith("ARROZ DIANA X").hasSize(200);
        });
    }

    @Test
    void readsAFourthPhotoInASecondRequestAndMergesTheParts() {
        reader.maxPhotos = 3;
        reader.answer("""
                {"isInvoice":true,"supplierName":"Central","invoiceNumber":"A1","total":null,
                 "lines":[{"description":"UNO","quantity":1,"unitPrice":1000,"lineTotal":1000}]}
                """);
        reader.answer("""
                {"isInvoice":true,"supplierName":"otro","total":3000,
                 "lines":[{"description":"DOS","quantity":1,"unitPrice":2000,"lineTotal":2000}]}
                """);

        var draft = service.read(List.of(jpeg(1), jpeg(2), jpeg(3), jpeg(4)));

        assertThat(reader.batchSizes).containsExactly(3, 1);
        assertThat(draft.supplierName()).isEqualTo("Central");
        assertThat(draft.total()).isEqualByComparingTo("3000");
        assertThat(draft.lines()).extracting(InvoiceDraftDto.Line::description).containsExactly("UNO", "DOS");
        assertThat(draft.alerts()).extracting(InvoiceDraftDto.Alert::field).contains("photos");
    }

    @Test
    void returnsOneFingerprintPerPhotoInOrder() {
        reader.answer(invoiceWithLines("", 0));

        var hashes = service.read(List.of(jpeg(1), jpeg(2))).photoHashes();

        assertThat(hashes).hasSize(2).doesNotHaveDuplicates().allMatch(hash -> hash.matches("[0-9a-f]{64}"));
    }

    @Test
    void rejectsADocumentThatIsNotAnInvoice() {
        reader.answer("{\"isInvoice\":false}");

        assertThatThrownBy(() -> service.read(List.of(jpeg(1))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("no parece una factura");
    }

    @Test
    void rejectsInvalidPhotosBeforeCallingTheProvider() {
        var five = List.of(jpeg(1), jpeg(2), jpeg(3), jpeg(4), jpeg(5));
        var text = new InvoicePhoto("not an image".getBytes());
        var huge = new InvoicePhoto(Arrays.copyOf(jpeg(1).content(), 5 * 1024 * 1024 + 1));

        for (List<InvoicePhoto> photos : List.of(List.<InvoicePhoto>of(), five, List.of(text), List.of(huge))) {
            assertThatThrownBy(() -> service.read(photos)).isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(reader.batchSizes).isEmpty();
    }

    @Test
    void requiresAStore() {
        TenantContext.clear();

        assertThatThrownBy(() -> service.read(List.of(jpeg(1)))).isInstanceOf(IllegalStateException.class);
        assertThat(reader.batchSizes).isEmpty();
    }

    private static String invoiceWithLines(String lines, int total) {
        return """
                {"isInvoice":true,"supplierName":"Central","invoiceNumber":"A1","issueDate":"2026-11-03",
                 "total":%d,"lines":[%s]}
                """.formatted(total, lines);
    }

    private static InvoicePhoto jpeg(int marker) {
        return new InvoicePhoto(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) marker});
    }

    private static final class FakeReader implements InvoiceReader {
        private final Deque<JsonNode> answers = new ArrayDeque<>();
        private final List<Integer> batchSizes = new ArrayList<>();
        private int maxPhotos = 3;

        void answer(String json) {
            answers.add(JSON.readTree(json));
        }

        @Override
        public int maxPhotosPerRequest() {
            return maxPhotos;
        }

        @Override
        public JsonNode read(List<Photo> photos) {
            batchSizes.add(photos.size());
            return answers.removeFirst();
        }
    }
}
