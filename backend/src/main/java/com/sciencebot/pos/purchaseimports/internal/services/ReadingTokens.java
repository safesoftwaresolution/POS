package com.sciencebot.pos.purchaseimports.internal.services;

import com.sciencebot.pos.purchaseimports.InvoiceDraftDto;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;

/**
 * Signs a reading so that confirming can trust what the model read, and which photos it saw, without storing
 * anything while reading. The key is derived from the application secret for this purpose only.
 */
@Component
@ConditionalOnProperty(name = "purchase-imports.enabled", havingValue = "true")
class ReadingTokens {
    private static final String ALGORITHM = "HmacSHA256";
    private static final Duration LIFETIME = Duration.ofHours(24);
    private static final int MAX_TOKEN_LENGTH = 512 * 1024;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final byte[] key;

    ReadingTokens(@Value("${security.jwt.secret}") String secret) {
        this.key = hmac(secret.getBytes(StandardCharsets.UTF_8), "purchase-import-reading");
    }

    record Reading(Long storeId, Instant expiresAt, InvoiceDraftDto draft) {}

    String sign(Long storeId, InvoiceDraftDto draft) {
        byte[] body = JSON.writeValueAsBytes(new Reading(storeId, Instant.now().plus(LIFETIME), draft));
        String payload = encode(body);
        return payload + "." + encode(hmac(key, payload));
    }

    /** @return the signed draft, only if the token is intact, current and from this store */
    InvoiceDraftDto verify(Long storeId, String token) {
        if (token != null && token.length() <= MAX_TOKEN_LENGTH) {
            int dot = token.lastIndexOf('.');
            if (dot > 0) {
                String payload = token.substring(0, dot);
                byte[] expected = encode(hmac(key, payload)).getBytes(StandardCharsets.US_ASCII);
                byte[] actual = token.substring(dot + 1).getBytes(StandardCharsets.US_ASCII);
                if (MessageDigest.isEqual(expected, actual)) {
                    Reading reading = JSON.readValue(Base64.getUrlDecoder().decode(payload), Reading.class);
                    if (reading.storeId().equals(storeId) && reading.expiresAt().isAfter(Instant.now())) {
                        return reading.draft();
                    }
                }
            }
        }
        throw new IllegalArgumentException("La lectura ya no es válida: vuelve a leer las fotos de la factura");
    }

    private static String encode(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static byte[] hmac(byte[] key, String data) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(key, ALGORITHM));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException("HMAC-SHA256 no disponible", impossible);
        }
    }
}
