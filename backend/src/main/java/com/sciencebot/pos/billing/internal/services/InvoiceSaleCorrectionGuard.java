package com.sciencebot.pos.billing.internal.services;

import com.sciencebot.pos.billing.internal.repositories.ElectronicInvoiceRepository;
import com.sciencebot.pos.sales.SaleCorrectionGuard;
import org.springframework.stereotype.Component;

/** A sale with an electronic invoice, in any state, is a fiscal document: it is corrected with a credit note. */
@Component
class InvoiceSaleCorrectionGuard implements SaleCorrectionGuard {

    private final ElectronicInvoiceRepository invoices;

    InvoiceSaleCorrectionGuard(ElectronicInvoiceRepository invoices) {
        this.invoices = invoices;
    }

    @Override
    public void assertCorrectable(Long storeId, Long saleId) {
        if (invoices.findBySaleIdAndStoreId(saleId, storeId).isPresent()) {
            throw new IllegalArgumentException("La venta tiene factura electrónica y no se puede corregir por aquí");
        }
    }
}
