package com.sciencebot.pos.payments;

/**
 * Online payments with the platform's payment provider (Wompi). The only entry point other modules may use.
 *
 * <p>Errors (mapped to HTTP by the global handler): {@link IllegalStateException} = 409,
 * {@link IllegalArgumentException} = 400, {@link jakarta.persistence.EntityNotFoundException} = 404 and
 * {@link PaymentProviderUnavailableException} = 502.
 */
public interface PaymentFacade {

    /** @return {@code payments.wompi.enabled}; false means no checkout can be started. */
    boolean isOnlinePaymentEnabled();

    /**
     * Creates a new attempt (a fresh unique reference every time) and its signed checkout URL.
     *
     * @throws IllegalStateException when online payments are disabled (409 "Los pagos en línea no están
     *         disponibles") or the same purpose/purposeId already has a PENDING attempt with a provider
     *         transaction (409 "Ya hay un pago en proceso para esta solicitud")
     * @throws IllegalArgumentException when the command is incomplete, the purpose is unknown or the amount is not
     *         positive or has fractions of a cent
     */
    CheckoutDto createCheckout(CreateCheckoutCommand command);

    /**
     * Queries the provider for the transaction (outside any database transaction), checks that its reference is an
     * attempt of {@code storeId} and applies it. Publishes {@link PaymentApprovedEvent} the first time it turns the
     * attempt APPROVED; repeated calls change nothing.
     *
     * @throws IllegalStateException when online payments are disabled (409)
     * @throws IllegalArgumentException when {@code transactionId} does not match {@code [A-Za-z0-9-]{1,64}} (400)
     * @throws jakarta.persistence.EntityNotFoundException when the reference is not an attempt of that store (404)
     * @throws PaymentProviderUnavailableException when the provider fails or answers something invalid (502)
     */
    PaymentSyncDto syncTransaction(Long storeId, String transactionId);
}
