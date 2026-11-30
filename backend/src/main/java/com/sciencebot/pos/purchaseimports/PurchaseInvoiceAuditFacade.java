package com.sciencebot.pos.purchaseimports;

/** Read-only access to the evidence of the current store. Available even when reading invoices is disabled. */
public interface PurchaseInvoiceAuditFacade {

    record PhotoContent(byte[] content, String contentType) {}

    PurchaseInvoiceAuditDto getByPurchase(Long purchaseId);

    PhotoContent loadPhoto(Long purchaseId, int position);
}
