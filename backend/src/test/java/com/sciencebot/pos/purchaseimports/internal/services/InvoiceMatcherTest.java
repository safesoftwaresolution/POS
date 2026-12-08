package com.sciencebot.pos.purchaseimports.internal.services;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.products.ProductDto;
import com.sciencebot.pos.products.ProductFacade;
import com.sciencebot.pos.purchaseimports.InvoiceMatchDto;
import com.sciencebot.pos.purchaseimports.MatchInvoiceCommand;
import com.sciencebot.pos.purchaseimports.internal.entities.PurchaseLineAlias;
import com.sciencebot.pos.purchaseimports.internal.repositories.PurchaseLineAliasRepository;
import com.sciencebot.pos.purchases.PurchaseDto;
import com.sciencebot.pos.purchases.PurchaseFacade;
import com.sciencebot.pos.suppliers.SupplierDto;
import com.sciencebot.pos.suppliers.SupplierFacade;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class InvoiceMatcherTest {

    private final SupplierFacade suppliers = mock(SupplierFacade.class);
    private final ProductFacade products = mock(ProductFacade.class);
    private final PurchaseFacade purchases = mock(PurchaseFacade.class);
    private final PurchaseLineAliasRepository aliases = mock(PurchaseLineAliasRepository.class);
    private final InvoiceMatcher matcher = new InvoiceMatcher(suppliers, products, purchases, aliases);

    @BeforeEach
    void setUp() {
        TenantContext.setStoreId(7L);
        catalog(product(1, "Gaseosa Cola 400 ml"), product(2, "Arroz Diana 500g"), product(3, "Panela"));
        supplierList(supplier(5, "Distribuidora Central S.A.S.", "900123456-7", true),
                supplier(6, "Lácteos del Valle", "800555111-2", true),
                supplier(8, "Inactivo", "700000000-1", false));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void suggestsTheSupplierByTaxIdWithOrWithoutTheCheckDigit() {
        assertThat(match(null, "otro nombre", "900.123.456", null).supplierId()).isEqualTo(5L);
    }

    @Test
    void suggestsTheSupplierByNameIgnoringAccentsAndCase() {
        assertThat(match(null, "LACTEOS DEL VALLE", null, null).supplierId()).isEqualTo(6L);
    }

    @Test
    void neverSuggestsAnInactiveOrUnknownSupplier() {
        assertThat(match(null, "Inactivo", "700000000-1", null).supplierId()).isNull();
        assertThat(match(null, "Nadie", "111111111", null).supplierId()).isNull();
    }

    @Test
    void rejectsASupplierThatDoesNotBelongToTheStore() {
        when(suppliers.getById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> match(99L, null, null, null)).isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    void usesTheRememberedProductAndUnitsPerPackage() {
        chosen(5);
        remembered(alias("gaseosa cola x12", 1, 12));

        var line = match(5L, null, null, null, "GASEOSA  Cola x12").lines().getFirst();

        assertThat(line.productId()).isEqualTo(1L);
        assertThat(line.unitsPerPackage()).isEqualTo(12);
        assertThat(line.source()).isEqualTo(InvoiceMatchDto.Source.REMEMBERED);
    }

    @Test
    void ignoresARememberedProductThatIsNoLongerActive() {
        chosen(5);
        remembered(alias("jabon", 404, 6));

        var line = match(5L, null, null, null, "Jabón").lines().getFirst();

        assertThat(line.productId()).isNull();
        assertThat(line.unitsPerPackage()).isEqualTo(1);
    }

    @Test
    void preselectsOnlyAnExactName_andOffersSimilarOnesAsCandidates() {
        var lines = match(null, null, null, null, "arroz diana 500G", "GASEOSA COLA 400 X12").lines();

        assertThat(lines.get(0).productId()).isEqualTo(2L);
        assertThat(lines.get(0).source()).isEqualTo(InvoiceMatchDto.Source.EXACT_NAME);
        assertThat(lines.get(1).productId()).isNull();
        assertThat(lines.get(1).candidates()).extracting(InvoiceMatchDto.Candidate::productId).containsExactly(1L);
    }

    @Test
    void doesNotPreselectWhenTwoProductsShareTheName() {
        catalog(product(3, "Panela"), product(4, "PANELA"));

        var line = match(null, null, null, null, "panela").lines().getFirst();

        assertThat(line.productId()).isNull();
        assertThat(line.candidates()).hasSize(2);
    }

    @Test
    void reportsAnAlreadyRegisteredInvoice() {
        chosen(5);
        when(purchases.findBySupplierInvoice(5L, "FE-1")).thenReturn(Optional.of(new PurchaseDto(
                40L, 5L, "Central", "FE-1", BigDecimal.TEN, "admin", LocalDateTime.of(2026, 11, 1, 9, 0), List.of())));

        assertThat(match(5L, null, null, "FE-1").duplicatePurchaseId()).isEqualTo(40L);
    }

    @Test
    void doesNotLookForDuplicatesWithoutSupplierOrNumber() {
        chosen(5);

        match(5L, null, null, "  ");
        match(null, "Nadie", null, "FE-1");

        verify(purchases, never()).findBySupplierInvoice(any(), any());
    }

    @Test
    void rejectsMoreLinesThanADraftCanHave() {
        var many = java.util.Collections.nCopies(201, "x").toArray(String[]::new);

        assertThatThrownBy(() -> match(null, null, null, null, many)).isInstanceOf(IllegalArgumentException.class);
    }

    private InvoiceMatchDto match(Long supplierId, String name, String taxId, String number, String... lines) {
        return matcher.match(new MatchInvoiceCommand(supplierId, name, taxId, number, List.of(lines)));
    }

    private void chosen(long id) {
        when(suppliers.getById(id)).thenReturn(Optional.of(supplier(id, "Central", "900123456-7", true)));
    }

    private void remembered(PurchaseLineAlias alias) {
        when(aliases.findByStoreIdAndSupplierIdAndDescriptionKeyIn(eq(7L), eq(5L), anyCollection()))
                .thenReturn(List.of(alias));
    }

    private void catalog(ProductDto... items) {
        when(products.searchProducts(isNull(), isNull(), eq(true), any())).thenReturn(new PageImpl<>(List.of(items)));
    }

    private void supplierList(SupplierDto... items) {
        when(suppliers.searchSuppliers(isNull(), any())).thenReturn(new PageImpl<>(List.of(items)));
    }

    private static PurchaseLineAlias alias(String key, long productId, int units) {
        var alias = new PurchaseLineAlias();
        alias.setStoreId(7L);
        alias.setSupplierId(5L);
        alias.setDescriptionKey(key);
        alias.setProductId(productId);
        alias.setUnitsPerPackage(units);
        return alias;
    }

    private static SupplierDto supplier(long id, String name, String taxId, boolean active) {
        return new SupplierDto(id, name, taxId, null, null, null, null, active);
    }

    private static ProductDto product(long id, String name) {
        return new ProductDto(id, "P-" + id, null, name, "General", null, null, BigDecimal.ONE, BigDecimal.TEN,
                0, 0, true, null);
    }
}
