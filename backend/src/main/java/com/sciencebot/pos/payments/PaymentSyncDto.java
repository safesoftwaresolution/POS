package com.sciencebot.pos.payments;

/**
 * Outcome of querying the provider for a transaction and applying it to its attempt. {@code providerTransactionId} is
 * the transaction the attempt ended up with, which may not be the queried one (the payer retried).
 */
public record PaymentSyncDto(String reference, PaymentStatus status, String statusMessage, String purpose,
                             Long purposeId, String providerTransactionId) {
}
