package com.sciencebot.pos.payments.internal.services;

import com.sciencebot.pos.payments.internal.config.WompiProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Handles an event Wompi POSTs to the public webhook. Order: disabled → unreadable → signature/environment → event
 * type → known reference → apply. The signature is verified BEFORE anything is read from the transaction, and an
 * invalid one changes nothing. An unexpected failure is not caught here: the controller answers 5xx so Wompi retries.
 */
@Component
public class WompiWebhookHandler {

    public enum Result {
        /** Online payments are disabled: the endpoint answers 404. */
        DISABLED,
        /** Unreadable JSON, or without the signature fields: 400. */
        BAD_REQUEST,
        /** Wrong checksum or environment: 401, nothing touched. */
        INVALID_SIGNATURE,
        /** Valid event that needs no action (other event type or unknown reference): 200. */
        IGNORED,
        /** The transaction was applied to its attempt: 200. */
        APPLIED
    }

    private static final Logger log = LoggerFactory.getLogger(WompiWebhookHandler.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String TRANSACTION_UPDATED = "transaction.updated";

    private final WompiProperties properties;
    private final WompiSignatures signatures;
    private final PaymentApplier applier;

    WompiWebhookHandler(WompiProperties properties, WompiSignatures signatures, PaymentApplier applier) {
        this.properties = properties;
        this.signatures = signatures;
        this.applier = applier;
    }

    public Result handle(String body) {
        if (!properties.enabled()) {
            return Result.DISABLED;
        }
        JsonNode event;
        try {
            event = body == null ? null : JSON.readTree(body);
        } catch (JacksonException ex) {
            return Result.BAD_REQUEST;
        }
        if (event == null || !event.isObject() || !WompiSignatures.hasSignatureFields(event)) {
            return Result.BAD_REQUEST;
        }
        if (!properties.environment().eventValue().equals(event.path("environment").asString(null))
                || !signatures.isValidEventSignature(event)) {
            log.warn("Evento de Wompi rechazado: firma o ambiente inválidos");
            return Result.INVALID_SIGNATURE;
        }
        if (!TRANSACTION_UPDATED.equals(event.path("event").asString(null))) {
            return Result.IGNORED;
        }
        WompiTransaction transaction = WompiTransaction.fromJson(event.path("data").path("transaction"));
        if (transaction == null) {
            return Result.BAD_REQUEST;
        }
        if (applier.apply(transaction).isEmpty()) {
            log.warn("Evento de Wompi con una referencia desconocida: {}", transaction.reference());
            return Result.IGNORED;
        }
        return Result.APPLIED;
    }
}
