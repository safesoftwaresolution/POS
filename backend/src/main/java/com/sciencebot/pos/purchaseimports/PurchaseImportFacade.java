package com.sciencebot.pos.purchaseimports;

import java.util.List;

public interface PurchaseImportFacade {

    /** Reads one invoice from up to four photos. It does not write anything. */
    InvoiceDraftDto read(List<InvoicePhoto> photos);
}
