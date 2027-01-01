package com.sciencebot.pos.payments;

/**
 * Published, inside the transaction that marks the attempt APPROVED, when the provider confirmed a payment whose
 * amount and currency match the attempt. The listener runs synchronously: if it fails, the attempt stays PENDING.
 */
public record PaymentApprovedEvent(String reference, String purpose, Long purposeId, Long storeId,
                                   long amountInCents, String providerTransactionId) {
}
