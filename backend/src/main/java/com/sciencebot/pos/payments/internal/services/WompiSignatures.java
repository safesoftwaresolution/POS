package com.sciencebot.pos.payments.internal.services;

import com.sciencebot.pos.payments.internal.config.WompiProperties;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Wompi signatures: the integrity signature of a checkout and the checksum of an event. Both are SHA-256 in
 * hexadecimal over a concatenation that ends with a secret; neither the secrets nor the concatenations are logged.
 */
@Component
class WompiSignatures {

    private final WompiProperties properties;

    WompiSignatures(WompiProperties properties) {
        this.properties = properties;
    }

    /** SHA-256 hex of {@code reference + amountInCents + currency + integritySecret}, no separators. */
    String integritySignature(String reference, long amountInCents, String currency) {
        return sha256Hex(reference + amountInCents + currency + properties.integritySecret());
    }

    /**
     * Verifies the checksum of an event: the value of each property listed in {@code signature.properties} (read
     * from the event itself, in its order, resolved under {@code data}), then {@code timestamp}, then the events
     * secret. The comparison ignores case and takes the same time whatever the input.
     *
     * @return false when the checksum differs or a listed property cannot be resolved
     */
    boolean isValidEventSignature(JsonNode event) {
        JsonNode signature = event.path("signature");
        JsonNode properties = signature.path("properties");
        JsonNode checksum = signature.path("checksum");
        JsonNode timestamp = event.path("timestamp");
        if (!properties.isArray() || !checksum.isString() || !isScalar(timestamp)) {
            return false;
        }
        StringBuilder concatenated = new StringBuilder();
        for (JsonNode property : properties) {
            if (!property.isString()) {
                return false;
            }
            JsonNode value = resolve(event.path("data"), property.asString());
            if (!isScalar(value)) {
                return false;
            }
            concatenated.append(value.asString());
        }
        concatenated.append(timestamp.asString()).append(this.properties.eventsSecret());
        byte[] expected = sha256Hex(concatenated.toString()).getBytes(StandardCharsets.UTF_8);
        byte[] received = checksum.asString().trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expected, received);
    }

    /** True when the event carries everything needed to compute its checksum (otherwise the request is malformed). */
    static boolean hasSignatureFields(JsonNode event) {
        JsonNode signature = event.path("signature");
        return signature.path("properties").isArray() && signature.path("checksum").isString()
                && isScalar(event.path("timestamp"));
    }

    private static JsonNode resolve(JsonNode data, String dottedPath) {
        JsonNode current = data;
        for (String segment : dottedPath.split("\\.", -1)) {
            current = current.path(segment);
        }
        return current;
    }

    private static boolean isScalar(JsonNode node) {
        return node.isString() || node.isNumber() || node.isBoolean();
    }

    static String sha256Hex(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 no está disponible", ex);
        }
    }
}
