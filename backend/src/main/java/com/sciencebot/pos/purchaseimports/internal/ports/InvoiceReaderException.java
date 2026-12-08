package com.sciencebot.pos.purchaseimports.internal.ports;

/** Carries no cause or provider detail: both could echo credentials or invoice data. */
public class InvoiceReaderException extends RuntimeException {
    public InvoiceReaderException() {
        super("Invoice reader unavailable");
    }
}
