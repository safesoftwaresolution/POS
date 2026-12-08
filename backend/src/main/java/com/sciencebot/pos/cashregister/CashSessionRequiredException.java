package com.sciencebot.pos.cashregister;

/** The store requires a cash session to sell, and the user has none open. Mapped to 409 as an IllegalStateException. */
public class CashSessionRequiredException extends IllegalStateException {
    public CashSessionRequiredException() {
        super("Debes abrir tu caja antes de vender o cobrar en efectivo.");
    }
}
