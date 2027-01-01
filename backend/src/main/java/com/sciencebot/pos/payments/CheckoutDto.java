package com.sciencebot.pos.payments;

/** A started checkout: the browser must be sent to {@code checkoutUrl}. */
public record CheckoutDto(String reference, String checkoutUrl, long amountInCents, String currency) {
}
