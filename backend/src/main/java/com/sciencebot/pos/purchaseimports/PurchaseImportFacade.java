package com.sciencebot.pos.purchaseimports;

import com.sciencebot.pos.purchases.PurchaseDto;

import java.util.List;

public interface PurchaseImportFacade {

    /** Reads one invoice from up to four photos. It does not write anything. */
    InvoiceDraftDto read(List<InvoicePhoto> photos);

    /** Suggests supplier and products for a draft, and reports an already registered invoice. Writes nothing. */
    InvoiceMatchDto match(MatchInvoiceCommand command);

    /** The unit cost each line of a review would be saved with, using the store cost rule. Writes nothing. */
    InvoiceCostsDto previewCosts(InvoiceCostsCommand command);

    /**
     * Registers the reviewed invoice: new products, the purchase that raises stock and the evidence, all or
     * nothing. Repeating the call with the same idempotency key returns the same purchase.
     */
    PurchaseDto confirm(ConfirmInvoiceCommand command, List<InvoicePhoto> photos, String idempotencyKey);

    PurchaseImportSettingsDto getSettings();

    PurchaseImportSettingsDto saveSettings(PurchaseImportSettingsDto settings);
}
