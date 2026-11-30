package com.sciencebot.pos.purchases;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.purchases.internal.entities.Purchase;
import com.sciencebot.pos.purchases.internal.repositories.PurchaseRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Transactional
class PurchaseSupplierInvoiceLookupTest {

    @Autowired
    private PurchaseRepository repository;

    @Autowired
    private PurchaseFacade purchases;

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void ignoresSpacesAndCase_withinTheSameStoreAndSupplier() {
        repository.saveAndFlush(purchase(9001L, 5L, "fe 12 34"));

        TenantContext.setStoreId(9001L);
        assertThat(repository.findBySupplierInvoiceKey(9001L, 5L, "FE1234")).hasSize(1);
        assertThat(repository.findBySupplierInvoiceKey(9001L, 6L, "FE1234")).isEmpty();
        assertThat(repository.findBySupplierInvoiceKey(9002L, 5L, "FE1234")).isEmpty();
        assertThat(purchases.findBySupplierInvoice(5L, "   ")).isEmpty();
    }

    private static Purchase purchase(long store, long supplier, String number) {
        var purchase = new Purchase();
        purchase.setStoreId(store);
        purchase.setSupplierId(supplier);
        purchase.setInvoiceNumber(number);
        purchase.setUserId(1L);
        purchase.setTotalAmount(BigDecimal.TEN);
        return purchase;
    }
}
