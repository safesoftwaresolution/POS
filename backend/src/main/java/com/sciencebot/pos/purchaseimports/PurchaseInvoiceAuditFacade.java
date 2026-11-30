package com.sciencebot.pos.purchaseimports;

/** Read-only access to the evidence of the current store. Available even when reading invoices is disabled. */
public interface PurchaseInvoiceAuditFacade {

    record PhotoContent(byte[] content, String contentType) {}

    record Summary(Long purchaseId, String supplierName, String invoiceNumber, java.math.BigDecimal totalAmount,
            String confirmedBy, java.time.LocalDateTime confirmedAt) {}

    /** Purchases registered from photos, newest first. */
    org.springframework.data.domain.Page<Summary> list(org.springframework.data.domain.Pageable pageable);

    PurchaseInvoiceAuditDto getByPurchase(Long purchaseId);

    PhotoContent loadPhoto(Long purchaseId, int position);
}
