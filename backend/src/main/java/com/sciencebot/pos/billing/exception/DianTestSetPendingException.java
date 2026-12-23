package com.sciencebot.pos.billing.exception;

/** The test set was already sent and the DIAN has not answered yet, so sending it again is rejected. */
public class DianTestSetPendingException extends RuntimeException {

    public DianTestSetPendingException(Throwable cause) {
        super("The DIAN test set is already waiting for a response", cause);
    }
}
