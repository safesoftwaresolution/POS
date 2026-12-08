package com.sciencebot.pos.payments.internal.services;

import com.sciencebot.pos.payments.internal.config.WompiProperties;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WompiSignaturesTest {

    private static final String EVENTS_SECRET = "prod_events_OcHnIzeBl5socpwByQ4hA52Em3USQ93Z";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static WompiSignatures signatures(String eventsSecret, String integritySecret) {
        return new WompiSignatures(new WompiProperties(true, "production", "pub_prod_x", "prv_prod_x", eventsSecret,
                integritySecret, "", "https://checkout.wompi.co/p/"));
    }

    private static tools.jackson.databind.JsonNode event(String properties, String checksum) {
        return JSON.readTree("""
                {"event":"transaction.updated",
                 "data":{"transaction":{"id":"1234-1610641025-49201","amount_in_cents":4490000,"reference":"abc",
                         "status":"APPROVED"}},
                 "environment":"prod",
                 "signature":{"properties":%s,"checksum":"%s"},
                 "timestamp":1530291411,"sent_at":"2018-07-20T16:45:05.000Z"}
                """.formatted(properties, checksum));
    }

    /**
     * The worked example of Wompi's documentation (same properties, values, timestamp and secret). The checksum is the
     * real SHA-256 (openssl dgst -sha256) of the concatenation the documentation spells out; the documentation's
     * printed checksum (3476DDA5...) is NOT the SHA-256 of that concatenation, so it cannot be used as expected value.
     */
    @Test
    void documentedExample_concatenationIsValidatedWithItsRealSha256() {
        var event = event("[\"transaction.id\",\"transaction.status\",\"transaction.amount_in_cents\"]",
                "5a18ec5e8fdb7df463e9f94774cba8f583ba21bd04a09ceff2ea68a4bc0aefbe".toUpperCase()); // case-insensitive

        assertTrue(signatures(EVENTS_SECRET, "x").isValidEventSignature(event));
    }

    @Test
    void sha256Hex_ofTheDocumentedConcatenation() {
        assertEquals("5a18ec5e8fdb7df463e9f94774cba8f583ba21bd04a09ceff2ea68a4bc0aefbe", WompiSignatures.sha256Hex(
                "1234-1610641025-49201APPROVED44900001530291411" + EVENTS_SECRET));
    }

    @Test
    void propertiesAreReadFromTheEvent_aDifferentListStillValidates() {
        var event = event("[\"transaction.id\",\"transaction.status\"]",
                "6820c34acabab0972c2b08742fecf3ef30b082d46c57b8786b0e83f92a8926f7");

        assertTrue(signatures(EVENTS_SECRET, "x").isValidEventSignature(event));
    }

    @Test
    void propertyOrderComesFromTheEvent() {
        // reference + amount_in_cents (abc998 would need a different amount; here the order swaps the result)
        var reordered = event("[\"transaction.status\",\"transaction.id\"]",
                "6820c34acabab0972c2b08742fecf3ef30b082d46c57b8786b0e83f92a8926f7");

        assertFalse(signatures(EVENTS_SECRET, "x").isValidEventSignature(reordered));
    }

    @Test
    void wrongChecksum_wrongSecret_orUnresolvableProperty_areInvalid() {
        String good = "6820c34acabab0972c2b08742fecf3ef30b082d46c57b8786b0e83f92a8926f7";
        assertFalse(signatures(EVENTS_SECRET, "x").isValidEventSignature(
                event("[\"transaction.id\",\"transaction.status\"]", good.replace('6', '7'))));
        assertFalse(signatures("prod_events_other", "x").isValidEventSignature(
                event("[\"transaction.id\",\"transaction.status\"]", good)));
        assertFalse(signatures(EVENTS_SECRET, "x").isValidEventSignature(
                event("[\"transaction.id\",\"transaction.nope\"]", good)));
    }

    @Test
    void hasSignatureFields_requiresPropertiesChecksumAndTimestamp() {
        assertTrue(WompiSignatures.hasSignatureFields(event("[\"transaction.id\"]", "aa")));
        assertFalse(WompiSignatures.hasSignatureFields(JSON.readTree("{\"event\":\"transaction.updated\"}")));
        assertFalse(WompiSignatures.hasSignatureFields(
                JSON.readTree("{\"signature\":{\"properties\":[],\"checksum\":\"aa\"}}")));
    }

    @Test
    void integritySignature_knownValue() {
        // sha256("PLAN-5-ABC123" + "449000000" + "COP" + "test_integrity_abc"), computed outside the code under test
        assertEquals("8f324da579227c706a02c6c0d4d51482e0d0fb8dff8533d06d9a65f393c0a1c5",
                signatures(EVENTS_SECRET, "test_integrity_abc").integritySignature("PLAN-5-ABC123", 449000000L, "COP"));
    }
}
