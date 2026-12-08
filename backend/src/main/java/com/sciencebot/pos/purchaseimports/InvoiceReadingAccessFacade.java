package com.sciencebot.pos.purchaseimports;

/** Which stores may read invoices. Only the platform administrator changes it, even with the server switch off. */
public interface InvoiceReadingAccessFacade {

    InvoiceReadingAccessDto get(Long storeId);

    InvoiceReadingAccessDto set(Long storeId, boolean enabled);
}
