package com.sciencebot.pos.payments;

/** The payment provider could not be queried or answered something unusable (HTTP 502). Never carries a secret. */
public class PaymentProviderUnavailableException extends RuntimeException {

    public PaymentProviderUnavailableException(String message) {
        super(message);
    }

    public PaymentProviderUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
