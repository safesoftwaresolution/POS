package com.sciencebot.pos.purchaseimports;

import com.sciencebot.pos.purchaseimports.internal.ports.InvoiceReader;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;

/** Off by default: no provider, service or endpoint exists. */
@SpringBootTest
class PurchaseImportDisabledTest {

    @Autowired
    private ApplicationContext context;

    @Test
    void createsNoBeansByDefault() {
        assertThat(context.getBeansOfType(InvoiceReader.class)).isEmpty();
        assertThat(context.getBeansOfType(PurchaseImportFacade.class)).isEmpty();
        assertThat(context.containsBean("purchaseImportController")).isFalse();
    }
}
