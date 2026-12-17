package com.sciencebot.pos.purchaseimports;

import com.sciencebot.pos.categories.CategoryDto;
import com.sciencebot.pos.categories.CategoryFacade;
import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.products.ProductDto;
import com.sciencebot.pos.products.ProductFacade;
import com.sciencebot.pos.purchaseimports.ConfirmInvoiceCommand.Item;
import com.sciencebot.pos.purchaseimports.ConfirmInvoiceCommand.NewProduct;
import com.sciencebot.pos.purchaseimports.internal.ports.InvoiceReader;
import com.sciencebot.pos.purchases.PurchaseDto;
import com.sciencebot.pos.purchases.PurchaseFacade;
import com.sciencebot.pos.storage.PrivateStorageFacade;
import com.sciencebot.pos.suppliers.CreateSupplierCommand;
import com.sciencebot.pos.suppliers.SupplierFacade;
import com.sciencebot.pos.users.UserDto;
import com.sciencebot.pos.users.UserFacade;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Confirming a reviewed invoice against the real database: real products, stock and purchases. Only the
 * vision provider, the file storage and the user and category lookups are replaced. Every test uses its own
 * store, and there is no test transaction so that rollbacks behave as in production.
 */
@SpringBootTest(properties = "purchase-imports.enabled=true")
class InvoiceConfirmationFlowTest {

    private static final AtomicLong STORES = new AtomicLong(52_000);

    @Autowired
    private PurchaseImportFacade imports;
    @Autowired
    private PurchaseInvoiceAuditFacade audits;
    @Autowired
    private ProductFacade products;
    @Autowired
    private SupplierFacade suppliers;
    @Autowired
    private PurchaseFacade purchases;

    @Autowired
    private InvoiceReadingAccessFacade access;

    @MockitoBean
    private com.sciencebot.pos.stores.StoreFacade stores;
    @MockitoBean
    private InvoiceReader reader;
    @MockitoBean
    private PrivateStorageFacade storage;
    @MockitoBean(extraInterfaces = org.springframework.security.core.userdetails.UserDetailsService.class)
    private UserFacade users;
    @MockitoBean
    private CategoryFacade categories;

    private final Map<String, byte[]> files = new HashMap<>();
    private long store;
    private long supplierId;

    @BeforeEach
    void setUp() {
        store = STORES.incrementAndGet();
        TenantContext.setStoreId(store);
        when(stores.getById(any())).thenReturn(mock(com.sciencebot.pos.stores.StoreDto.class));
        access.set(store, true);
        SecurityContextHolder.getContext()
                .setAuthentication(new UsernamePasswordAuthenticationToken("owner", "x", List.of()));
        UserDto user = mock(UserDto.class);
        when(user.id()).thenReturn(1L);
        when(users.findByUsername("owner")).thenReturn(Optional.of(user));
        when(categories.getById(any())).thenReturn(Optional.of(mock(CategoryDto.class)));
        supplierId = suppliers.createSupplier(
                new CreateSupplierCommand("Central " + store, "NIT-" + store, null, null, null, null)).id();
        when(reader.maxPhotosPerRequest()).thenReturn(3);
        when(reader.read(any())).thenReturn(JsonMapper.builder().build().readTree(
                "{\"isInvoice\":true,\"invoiceNumber\":\"A1\",\"lines\":[]}"));
        when(storage.isAvailable()).thenReturn(true);
        when(storage.store(any(), anyString(), anyString())).thenAnswer(call -> {
            String key = "private/" + UUID.randomUUID();
            files.put(key, call.getArgument(0));
            return key;
        });
        when(storage.load(anyString())).thenAnswer(call -> files.get(call.<String>getArgument(0)));
        org.mockito.Mockito.doAnswer(call -> files.remove(call.<String>getArgument(0)))
                .when(storage).delete(anyString());
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
    }

    @Test
    void createsTheNewProductWithTheBoughtUnitsOnly_andKeepsTheEvidence() {
        var reading = imports.read(photos());

        PurchaseDto purchase = confirm(reading, "A1", key(), newProduct("N-1", "Gaseosa", "2000", "2", "12", "20000"));

        ProductDto product = products.findByInternalCodes(List.of("N-1")).getFirst();
        assertThat(product.quantityAvailable()).isEqualTo(24);
        // 20000 without VAT + 19 % = 23800 over 24 units, with VAT because that is the default rule.
        assertThat(product.purchasePrice()).isEqualByComparingTo("991.67");
        assertThat(files).hasSize(1);
        var audit = audits.getByPurchase(purchase.id());
        assertThat(audit.confirmedBy()).isEqualTo("owner");
        assertThat(audit.costIncludesTax()).isTrue();
        assertThat(audit.photos()).singleElement()
                .satisfies(photo -> assertThat(photo.sha256()).isEqualTo(reading.photoHashes().getFirst()));
        assertThat(audit.reading()).contains("A1");
        assertThat(audit.confirmed()).contains("Gaseosa");
        assertThat(audits.loadPhoto(purchase.id(), 0).content()).isEqualTo(photos().getFirst().content());
        assertThat(audits.list(Pageable.ofSize(5))).singleElement()
                .satisfies(summary -> assertThat(summary.purchaseId()).isEqualTo(purchase.id()));
    }

    @Test
    void addsTheSameProductTwiceWithoutLosingStock() {
        confirm(imports.read(photos()), "A1", key(), newProduct("N-2", "Arroz", "5000", "10", "1", "10000"));
        long productId = products.findByInternalCodes(List.of("N-2")).getFirst().id();

        confirm(imports.read(photos()), "A2", key(),
                existing(productId, "5", "1", "5000"), existing(productId, "3", "1", "6000"));

        assertThat(products.getById(productId).orElseThrow().quantityAvailable()).isEqualTo(18);
    }

    @Test
    void usesTheStoreRuleWhenCostExcludesTax() {
        imports.saveSettings(new PurchaseImportSettingsDto(false));

        confirm(imports.read(photos()), "A1", key(), false, null,
                newProduct("N-3", "Panela", "5000", "10", "1", "10000"));

        assertThat(products.findByInternalCodes(List.of("N-3")).getFirst().purchasePrice())
                .isEqualByComparingTo("1000");
    }

    @Test
    void remembersTheProductAndPackageForTheSupplier() {
        confirm(imports.read(photos()), "A1", key(), newProduct("N-4", "Gaseosa", "2000", "1", "12", "9000"));

        var match = imports.match(new MatchInvoiceCommand(supplierId, null, null, null, List.of("Línea Gaseosa")));

        assertThat(match.lines().getFirst().source()).isEqualTo(InvoiceMatchDto.Source.REMEMBERED);
        assertThat(match.lines().getFirst().unitsPerPackage()).isEqualTo(12);
    }

    /** weighed-products.md: a photo line reads units, not grams, so it never goes into a product sold by weight. */
    @Test
    void refusesALineForAProductSoldByWeight() {
        long meatId = products.createProduct(new com.sciencebot.pos.products.CreateProductCommand("W-1", null, "Carne",
                1L, null, new BigDecimal("18000"), new BigDecimal("28500"), 0, 0, null, null, BigDecimal.ZERO, null,
                null, null, true, null)).id();
        var reading = imports.read(photos());

        assertThatThrownBy(() -> confirm(reading, "A1", key(), existing(meatId, "5", "1", "90000")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Carne se vende por peso: regístralo en Compras");

        assertThat(products.getById(meatId).orElseThrow().quantityAvailable()).isZero();
        assertThat(purchases.searchPurchases(null, null, null, Pageable.ofSize(5))).isEmpty();
        assertThat(files).isEmpty();
    }

    @Test
    void savesNothingWhenOneProductFails() {
        var reading = imports.read(photos());

        // The second sale price is below its cost, which the product rules reject.
        assertThatThrownBy(() -> confirm(reading, "A1", key(),
                newProduct("N-5", "Bueno", "5000", "1", "1", "1000"),
                existing(999_999L, "1", "1", "100")))
                .isInstanceOf(RuntimeException.class);

        assertThat(products.findByInternalCodes(List.of("N-5"))).isEmpty();
        assertThat(purchases.searchPurchases(null, null, null, Pageable.ofSize(5))).isEmpty();
        assertThat(files).isEmpty();
    }

    @Test
    void aResendReturnsTheSamePurchaseWithoutAddingStockOrPhotos() {
        var reading = imports.read(photos());
        String key = key();
        var first = confirm(reading, "A1", key, newProduct("N-6", "Café", "5000", "4", "1", "4000"));

        var second = confirm(reading, "A1", key, newProduct("N-6", "Café", "5000", "4", "1", "4000"));

        assertThat(second.id()).isEqualTo(first.id());
        assertThat(products.findByInternalCodes(List.of("N-6")).getFirst().quantityAvailable()).isEqualTo(4);
        assertThat(files).hasSize(1);
    }

    @Test
    void rejectsAnInvoiceNumberAlreadyRegisteredForTheSupplier() {
        confirm(imports.read(photos()), "FE 1", key(), newProduct("N-7", "Sal", "5000", "1", "1", "100"));

        assertThatThrownBy(() -> confirm(imports.read(photos()), "fe1", key(),
                newProduct("N-8", "Azúcar", "5000", "1", "1", "100")))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rejectsPhotosOtherThanTheAnalyzedOnes() {
        var reading = imports.read(photos());
        var other = List.of(new InvoicePhoto(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 9}));

        assertThatThrownBy(() -> imports.confirm(command(reading, "A1", true, null,
                newProduct("N-9", "Sal", "5000", "1", "1", "100")), other, key()))
                .isInstanceOf(IllegalArgumentException.class);
        verify(storage, never()).store(any(), anyString(), anyString());
    }

    @Test
    void rejectsATamperedOrForeignReading() {
        var reading = imports.read(photos());
        var item = newProduct("N-10", "Sal", "5000", "1", "1", "100");

        assertThatThrownBy(() -> imports.confirm(new ConfirmInvoiceCommand(reading.readingToken() + "x", supplierId,
                "A1", true, true, null, List.of(item), null), photos(), key()))
                .isInstanceOf(IllegalArgumentException.class);
        long other = STORES.incrementAndGet();
        access.set(other, true);
        TenantContext.setStoreId(other);
        assertThatThrownBy(() -> imports.confirm(command(reading, "A1", true, null, item), photos(), key()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void neverTruncatesADecimalQuantity() {
        var reading = imports.read(photos());

        assertThatThrownBy(() -> confirm(reading, "A1", key(), newProduct("N-11", "Queso", "9000", "2.5", "1", "100")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void asksForAnotherReviewWhenTheCostRuleChanged() {
        var reading = imports.read(photos());
        imports.saveSettings(new PurchaseImportSettingsDto(false));

        assertThatThrownBy(() -> confirm(reading, "A1", key(), newProduct("N-12", "Sal", "5000", "1", "1", "100")))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void savesNothingWhenThePhotoCannotBeStored() {
        var reading = imports.read(photos());
        when(storage.store(any(), anyString(), anyString())).thenThrow(new IllegalStateException("down"));

        assertThatThrownBy(() -> confirm(reading, "A1", key(), newProduct("N-13", "Sal", "5000", "1", "1", "100")))
                .isInstanceOf(IllegalStateException.class);
        assertThat(products.findByInternalCodes(List.of("N-13"))).isEmpty();
    }

    @Test
    void doesNotShowTheEvidenceToAnotherStore() {
        var purchase = confirm(imports.read(photos()), "A1", key(),
                newProduct("N-14", "Sal", "5000", "1", "1", "100"));

        TenantContext.setStoreId(STORES.incrementAndGet());

        assertThatThrownBy(() -> audits.getByPurchase(purchase.id()))
                .isInstanceOf(jakarta.persistence.EntityNotFoundException.class);
        assertThatThrownBy(() -> audits.loadPhoto(purchase.id(), 0))
                .isInstanceOf(jakarta.persistence.EntityNotFoundException.class);
    }

    @Test
    void createsTheNewSupplierWithThePurchase_andRemembersItsLines() {
        var purchase = imports.confirm(withNewSupplier("Luchos Distribuciones", "901043766-6",
                newProduct("S-1", "Chocolatina", "2000", "1", "50", "41000")), photos(), key());

        var created = suppliers.getById(purchase.supplierId()).orElseThrow();
        assertThat(created.companyName()).isEqualTo("Luchos Distribuciones");
        assertThat(created.taxId()).isEqualTo("901043766-6");
        var match = imports.match(new MatchInvoiceCommand(null, "otro nombre", "901.043.766", null,
                List.of("Línea Chocolatina")));
        assertThat(match.supplierId()).isEqualTo(created.id());
        assertThat(match.lines().getFirst().unitsPerPackage()).isEqualTo(50);
    }

    @Test
    void doesNotKeepTheNewSupplierWhenTheConfirmationFails() {
        long before = supplierCount();

        assertThatThrownBy(() -> imports.confirm(withNewSupplier("Efímero", "800111222-3",
                existing(999_999L, "1", "1", "100")), photos(), key()))
                .isInstanceOf(RuntimeException.class);

        assertThat(supplierCount()).isEqualTo(before);
    }

    @Test
    void aResendDoesNotCreateTheSupplierTwice() {
        var command = withNewSupplier("Una vez", "800999111-2",
                newProduct("S-2", "Sal", "5000", "1", "1", "100"));
        String key = key();
        var first = imports.confirm(command, photos(), key);
        long after = supplierCount();

        assertThat(imports.confirm(command, photos(), key).id()).isEqualTo(first.id());
        assertThat(supplierCount()).isEqualTo(after);
    }

    @Test
    void refusesToDuplicateASupplierKnownByTaxIdOrName() {
        var item = newProduct("S-3", "Sal", "5000", "1", "1", "100");
        suppliers.createSupplier(new CreateSupplierCommand("Lácteos del Valle", "900555444-1",
                null, null, null, null));
        long before = supplierCount();

        for (var command : List.of(withNewSupplier("Otro nombre", "900.555.444", item),
                withNewSupplier("LACTEOS DEL VALLE", "111222333-4", item))) {
            assertThatThrownBy(() -> imports.confirm(command, photos(), key()))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Lácteos del Valle");
        }
        assertThat(supplierCount()).isEqualTo(before);
        verify(storage, never()).store(any(), anyString(), anyString());
    }

    @Test
    void needsExactlyOneSupplier_andTheCompleteDataOfANewOne() {
        var reading = imports.read(photos());
        var item = newProduct("S-4", "Sal", "5000", "1", "1", "100");
        var newSupplier = new ConfirmInvoiceCommand.NewSupplier("Nuevo", "800123123-1");

        for (var command : List.of(
                new ConfirmInvoiceCommand(reading.readingToken(), supplierId, "A1", true, false, null,
                        List.of(item), newSupplier),
                new ConfirmInvoiceCommand(reading.readingToken(), null, "A1", true, false, null,
                        List.of(item), null),
                new ConfirmInvoiceCommand(reading.readingToken(), null, "A1", true, false, null,
                        List.of(item), new ConfirmInvoiceCommand.NewSupplier("Sin NIT", " ")))) {
            assertThatThrownBy(() -> imports.confirm(command, photos(), key()))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void previewsTheSameUnitCostThatIsSavedLater_withoutWritingAnything() {
        var items = List.of(newProduct("P-1", "Gaseosa", "2000", "2", "12", "20000"),
                newProduct("P-2", "Arroz", "20000", "1", "1", "10000"));

        var preview = imports.previewCosts(new InvoiceCostsCommand(false, new BigDecimal("3000"), items));

        assertThat(preview.costIncludesTax()).isTrue();
        assertThat(products.findByInternalCodes(List.of("P-1", "P-2"))).isEmpty();
        var purchase = confirm(imports.read(photos()), "A1", key(), true, new BigDecimal("3000"),
                items.toArray(Item[]::new));
        assertThat(preview.total()).isEqualByComparingTo(purchase.totalAmount());
        assertThat(preview.unitCosts().get(0))
                .isEqualByComparingTo(products.findByInternalCodes(List.of("P-1")).getFirst().purchasePrice());
        assertThat(preview.unitCosts().get(1))
                .isEqualByComparingTo(products.findByInternalCodes(List.of("P-2")).getFirst().purchasePrice());
    }

    @Test
    void previewsOnlyTheLinesThatCanBeCalculated() {
        var excluded = new Item("Fuera", true, null, null, null, null, new BigDecimal("100"), null, null, null,
                null, null);

        var preview = imports.previewCosts(new InvoiceCostsCommand(false, null, List.of(
                existing(1L, "2", "1", "1000"), existing(1L, "2.5", "1", "1000"), excluded,
                existing(1L, "1", "1", "-5"))));

        assertThat(preview.unitCosts()).hasSize(4);
        assertThat(preview.unitCosts().get(0)).isEqualByComparingTo("595");
        assertThat(preview.unitCosts().subList(1, 4)).containsOnlyNulls();
        // A total without every received line would look like the whole purchase.
        assertThat(preview.total()).isNull();
        assertThat(imports.previewCosts(new InvoiceCostsCommand(false, null,
                List.of(existing(1L, "3", "1", "10000"), excluded))).total()).isEqualByComparingTo("11900.01");
        assertThat(imports.previewCosts(new InvoiceCostsCommand(null, null,
                List.of(existing(1L, "2", "1", "1000")))).unitCosts()).containsOnlyNulls();
    }

    @Test
    void changesTheSalePriceTypedDuringTheReview() {
        confirm(imports.read(photos()), "A1", key(), newProduct("P-3", "Café", "1500", "10", "1", "10000"));
        long productId = products.findByInternalCodes(List.of("P-3")).getFirst().id();

        confirm(imports.read(photos()), "A2", key(), repriced(productId, "10", "20000", "3000"));

        ProductDto product = products.getById(productId).orElseThrow();
        assertThat(product.salePrice()).isEqualByComparingTo("3000");
        assertThat(product.purchasePrice()).isEqualByComparingTo("2380");
        assertThat(product.quantityAvailable()).isEqualTo(20);
    }

    @Test
    void asksForANewSalePriceBeforeSavingAnythingWhenTheCostIsHigher() {
        confirm(imports.read(photos()), "A1", key(), newProduct("P-4", "Té", "1500", "10", "1", "10000"));
        long productId = products.findByInternalCodes(List.of("P-4")).getFirst().id();
        var reading = imports.read(photos());

        for (var item : List.of(existing(productId, "10", "1", "20000"),
                repriced(productId, "10", "20000", "2000"))) {
            assertThatThrownBy(() -> confirm(reading, "A2", key(), item))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Línea 1")
                    .hasMessageContaining("2380");
        }
        assertThat(files).hasSize(1);
        assertThat(products.getById(productId).orElseThrow().salePrice()).isEqualByComparingTo("1500");
    }

    @Test
    void rejectsContradictoryOrMisplacedSalePrices() {
        confirm(imports.read(photos()), "A1", key(), newProduct("P-5", "Sal", "5000", "1", "1", "100"));
        long productId = products.findByInternalCodes(List.of("P-5")).getFirst().id();
        var reading = imports.read(photos());
        Item created = newProduct("P-6", "Otro", "5000", "1", "1", "100");
        Item misplaced = new Item(created.description(), false, null, created.newProduct(), created.quantity(),
                created.unitsPerPackage(), created.amount(), null, created.taxRate(), null, null,
                new BigDecimal("6000"));

        for (var items : List.of(
                new Item[] {repriced(productId, "1", "100", "6000"), repriced(productId, "1", "100", "7000")},
                new Item[] {repriced(productId, "1", "100", "-1")},
                new Item[] {misplaced})) {
            assertThatThrownBy(() -> confirm(reading, "A2", key(), items))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(products.getById(productId).orElseThrow().salePrice()).isEqualByComparingTo("5000");
    }

    @Test
    void rejectsASalePriceOnALineThatIsNotReceived() {
        confirm(imports.read(photos()), "A1", key(), newProduct("P-7", "Sal", "5000", "1", "1", "100"));
        long productId = products.findByInternalCodes(List.of("P-7")).getFirst().id();
        var reading = imports.read(photos());
        var excluded = new Item("Fuera", true, null, null, null, null, new BigDecimal("100"), null, null, null,
                null, new BigDecimal("9000"));

        assertThatThrownBy(() -> confirm(reading, "A2", key(), existing(productId, "1", "1", "100"), excluded))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Línea 2");
    }

    private ConfirmInvoiceCommand withNewSupplier(String name, String taxId, Item item) {
        return new ConfirmInvoiceCommand(imports.read(photos()).readingToken(), null, "A1", true, false, null,
                List.of(item), new ConfirmInvoiceCommand.NewSupplier(name, taxId));
    }

    private long supplierCount() {
        return suppliers.searchSuppliers(null, Pageable.ofSize(100)).getTotalElements();
    }

    private PurchaseDto confirm(InvoiceDraftDto reading, String number, String key, Item... items) {
        return confirm(reading, number, key, true, null, items);
    }

    private PurchaseDto confirm(InvoiceDraftDto reading, String number, String key, boolean rule,
            BigDecimal invoiceDiscount, Item... items) {
        return imports.confirm(command(reading, number, rule, invoiceDiscount, items), photos(), key);
    }

    private ConfirmInvoiceCommand command(InvoiceDraftDto reading, String number, boolean rule,
            BigDecimal invoiceDiscount, Item... items) {
        return new ConfirmInvoiceCommand(reading.readingToken(), supplierId, number, rule, false, invoiceDiscount,
                new ArrayList<>(List.of(items)), null);
    }

    private static Item newProduct(String code, String name, String salePrice, String quantity, String units,
            String amount) {
        return new Item("Línea " + name, false, null,
                new NewProduct(code, null, name, 1L, null, new BigDecimal(salePrice)),
                new BigDecimal(quantity), new BigDecimal(units), new BigDecimal(amount), null,
                new BigDecimal("19"), null, null, null);
    }

    private static Item existing(long productId, String quantity, String units, String amount) {
        return new Item("Línea " + amount, false, productId, null, new BigDecimal(quantity), new BigDecimal(units),
                new BigDecimal(amount), null, new BigDecimal("19"), null, null, null);
    }

    private static Item repriced(long productId, String quantity, String amount, String salePrice) {
        return new Item("Línea " + amount, false, productId, null, new BigDecimal(quantity), BigDecimal.ONE,
                new BigDecimal(amount), null, new BigDecimal("19"), null, null, new BigDecimal(salePrice));
    }

    private static List<InvoicePhoto> photos() {
        return List.of(new InvoicePhoto(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1}));
    }

    private static String key() {
        return UUID.randomUUID().toString();
    }
}
