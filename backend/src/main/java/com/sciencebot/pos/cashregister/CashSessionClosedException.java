package com.sciencebot.pos.cashregister;

/** The session was closed while the operation was in flight, so the operation is rejected and rolled back. */
public class CashSessionClosedException extends IllegalStateException {
    public CashSessionClosedException() {
        super("Tu caja se cerró mientras se registraba la operación. Abre una caja nueva e inténtalo de nuevo.");
    }
}
