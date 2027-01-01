package com.sciencebot.pos.payments.internal.services;

import com.sciencebot.pos.payments.PaymentStatus;
import tools.jackson.databind.JsonNode;

/** The part of a Wompi transaction the module needs, read from a webhook event or from {@code GET /transactions}. */
record WompiTransaction(String id, String reference, String status, long amountInCents, String currency,
                        String paymentMethodType, String statusMessage) {

    /**
     * Reads a transaction object ({@code data.transaction} of an event, or {@code data} of the query response).
     *
     * @return null when a required field is missing or malformed
     */
    static WompiTransaction fromJson(JsonNode node) {
        if (node == null || !node.isObject()) {
            return null;
        }
        JsonNode id = node.path("id");
        JsonNode reference = node.path("reference");
        JsonNode status = node.path("status");
        JsonNode amount = node.path("amount_in_cents");
        JsonNode currency = node.path("currency");
        if (!id.isString() || !reference.isString() || !status.isString() || !amount.isIntegralNumber()
                || !currency.isString()) {
            return null;
        }
        return new WompiTransaction(id.asString(), reference.asString(), status.asString(), amount.asLong(),
                currency.asString(), optionalText(node.path("payment_method_type")),
                optionalText(node.path("status_message")));
    }

    private static String optionalText(JsonNode node) {
        return node.isString() ? node.asString() : null;
    }

    /** The provider's status as a payment status; an unknown value counts as PENDING (nothing is decided on it). */
    PaymentStatus paymentStatus() {
        return switch (status) {
            case "APPROVED" -> PaymentStatus.APPROVED;
            case "DECLINED" -> PaymentStatus.DECLINED;
            case "VOIDED" -> PaymentStatus.VOIDED;
            case "ERROR" -> PaymentStatus.ERROR;
            default -> PaymentStatus.PENDING;
        };
    }
}
