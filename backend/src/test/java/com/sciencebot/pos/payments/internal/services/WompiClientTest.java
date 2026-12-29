package com.sciencebot.pos.payments.internal.services;

import com.sciencebot.pos.payments.PaymentProviderUnavailableException;
import com.sciencebot.pos.payments.internal.config.WompiProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class WompiClientTest {

    private MockRestServiceServer server;
    private WompiClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new WompiClient(new WompiProperties(true, "sandbox", "pub_test_a", "prv_test_PRIVATE", "test_events_a",
                "test_integrity_a", "", "https://checkout.wompi.co/p/"), builder.build());
    }

    @Test
    void fetchTransaction_callsTheEnvironmentApiWithTheBearerPrivateKey_andReadsTheTransaction() {
        server.expect(requestTo("https://sandbox.wompi.co/v1/transactions/1234-5-6"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer prv_test_PRIVATE"))
                .andRespond(withSuccess("""
                        {"data":{"id":"1234-5-6","reference":"PLAN-1-ABC","status":"APPROVED","amount_in_cents":4490000,
                                 "currency":"COP","payment_method_type":"CARD","status_message":null}}
                        """, MediaType.APPLICATION_JSON));

        WompiTransaction transaction = client.fetchTransaction("1234-5-6");

        assertEquals("PLAN-1-ABC", transaction.reference());
        assertEquals("APPROVED", transaction.status());
        assertEquals(4490000L, transaction.amountInCents());
        assertEquals("COP", transaction.currency());
        assertEquals("CARD", transaction.paymentMethodType());
        server.verify();
    }

    @Test
    void fetchTransaction_providerError_becomesUnavailable_withoutTheKeyInTheMessage() {
        server.expect(requestTo("https://sandbox.wompi.co/v1/transactions/1234-5-6"))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        PaymentProviderUnavailableException ex = assertThrows(PaymentProviderUnavailableException.class,
                () -> client.fetchTransaction("1234-5-6"));

        assertEquals("No se pudo consultar el pago en Wompi", ex.getMessage());
    }

    @Test
    void fetchTransaction_invalidBody_orAnotherTransaction_isUnavailable() {
        server.expect(requestTo("https://sandbox.wompi.co/v1/transactions/1234-5-6"))
                .andRespond(withSuccess("not json", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://sandbox.wompi.co/v1/transactions/1234-5-6"))
                .andRespond(withSuccess("{\"data\":{\"id\":\"1234-5-6\"}}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://sandbox.wompi.co/v1/transactions/1234-5-6"))
                .andRespond(withSuccess("""
                        {"data":{"id":"OTHER","reference":"R","status":"APPROVED","amount_in_cents":1,"currency":"COP"}}
                        """, MediaType.APPLICATION_JSON));

        for (int i = 0; i < 3; i++) {
            assertThrows(PaymentProviderUnavailableException.class, () -> client.fetchTransaction("1234-5-6"));
        }
    }
}
