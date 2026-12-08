package com.sciencebot.pos.payments.internal.services;

import com.sciencebot.pos.config.http.OutboundHttp;
import com.sciencebot.pos.payments.PaymentProviderUnavailableException;
import com.sciencebot.pos.payments.internal.config.WompiProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Queries Wompi's {@code GET /transactions/{id}} with the private key. Call it OUTSIDE any database transaction.
 * Failures become {@link PaymentProviderUnavailableException}; the private key is never logged or put in a message.
 */
@Component
class WompiClient {

    static final String UNAVAILABLE_MESSAGE = "No se pudo consultar el pago en Wompi";

    private static final Logger log = LoggerFactory.getLogger(WompiClient.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final WompiProperties properties;
    private final RestClient restClient;

    @Autowired
    WompiClient(WompiProperties properties) {
        this(properties, OutboundHttp.restClient());
    }

    WompiClient(WompiProperties properties, RestClient restClient) {
        this.properties = properties;
        this.restClient = restClient;
    }

    WompiTransaction fetchTransaction(String transactionId) {
        String body;
        try {
            body = restClient.get()
                    .uri(properties.apiUrl() + "/transactions/{id}", transactionId)
                    .header("Authorization", "Bearer " + properties.privateKey())
                    .header("Accept", "application/json")
                    .retrieve()
                    .body(String.class);
        } catch (RestClientException ex) {
            // The exception message may echo the request; log only its type.
            log.warn("Wompi no respondió la consulta de la transacción {}: {}", transactionId,
                    ex.getClass().getSimpleName());
            throw new PaymentProviderUnavailableException(UNAVAILABLE_MESSAGE, ex);
        }
        WompiTransaction transaction;
        try {
            transaction = body == null ? null : WompiTransaction.fromJson(JSON.readTree(body).path("data"));
        } catch (JacksonException ex) {
            transaction = null;
        }
        if (transaction == null) {
            log.warn("Wompi respondió algo ilegible para la transacción {}", transactionId);
            throw new PaymentProviderUnavailableException(UNAVAILABLE_MESSAGE);
        }
        if (!transactionId.equals(transaction.id())) {
            log.warn("Wompi respondió otra transacción a la consulta de {}", transactionId);
            throw new PaymentProviderUnavailableException(UNAVAILABLE_MESSAGE);
        }
        return transaction;
    }
}
