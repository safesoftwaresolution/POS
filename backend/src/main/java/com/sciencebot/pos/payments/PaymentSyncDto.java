package com.sciencebot.pos.payments;

/** Outcome of querying the provider for a transaction and applying it to its attempt. */
public record PaymentSyncDto(String reference, PaymentStatus status, String statusMessage, String purpose,
                             Long purposeId) {
}
