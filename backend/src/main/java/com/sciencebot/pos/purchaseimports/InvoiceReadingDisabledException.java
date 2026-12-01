package com.sciencebot.pos.purchaseimports;

/** The server reads invoices, but the platform administrator has not activated it for this store. */
public class InvoiceReadingDisabledException extends RuntimeException {
    public InvoiceReadingDisabledException() {
        super("La lectura de facturas no está activada para tu tienda.");
    }
}
