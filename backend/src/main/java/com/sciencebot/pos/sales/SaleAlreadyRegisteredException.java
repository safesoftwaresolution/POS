package com.sciencebot.pos.sales;

/** The retry key already recorded a sale and this request carries a different ticket. */
public class SaleAlreadyRegisteredException extends RuntimeException {
    public SaleAlreadyRegisteredException(String invoiceNumber) {
        super("Este cobro ya había quedado registrado como " + invoiceNumber
                + " con un ticket distinto. Revísalo en Ventas antes de volver a cobrar.");
    }
}
