package com.sciencebot.pos.payments.internal.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * Wompi settings read from {@code payments.wompi.*}. Secrets live only in the environment; this class never
 * logs them and has no {@code toString}.
 */
@Component
public class WompiProperties {

    /** The two Wompi environments with the prefix each key must carry. */
    public enum Environment {
        SANDBOX("sandbox", "test", "https://sandbox.wompi.co/v1", "pub_test_", "prv_test_", "test_events_",
                "test_integrity_"),
        PRODUCTION("production", "prod", "https://production.wompi.co/v1", "pub_prod_", "prv_prod_", "prod_events_",
                "prod_integrity_");

        private final String propertyValue;
        private final String eventValue;
        private final String defaultApiUrl;
        private final String publicKeyPrefix;
        private final String privateKeyPrefix;
        private final String eventsSecretPrefix;
        private final String integritySecretPrefix;

        Environment(String propertyValue, String eventValue, String defaultApiUrl, String publicKeyPrefix,
                    String privateKeyPrefix, String eventsSecretPrefix, String integritySecretPrefix) {
            this.propertyValue = propertyValue;
            this.eventValue = eventValue;
            this.defaultApiUrl = defaultApiUrl;
            this.publicKeyPrefix = publicKeyPrefix;
            this.privateKeyPrefix = privateKeyPrefix;
            this.eventsSecretPrefix = eventsSecretPrefix;
            this.integritySecretPrefix = integritySecretPrefix;
        }

        /** Value of {@code payments.wompi.environment}. */
        public String propertyValue() { return propertyValue; }

        /** Value of the {@code environment} field of a Wompi event ({@code test} / {@code prod}). */
        public String eventValue() { return eventValue; }

        public String defaultApiUrl() { return defaultApiUrl; }

        public String publicKeyPrefix() { return publicKeyPrefix; }

        public String privateKeyPrefix() { return privateKeyPrefix; }

        public String eventsSecretPrefix() { return eventsSecretPrefix; }

        public String integritySecretPrefix() { return integritySecretPrefix; }

        /** Environment whose configured name is {@code value} (case-insensitive), or null when unknown. */
        static Environment fromProperty(String value) {
            if (value == null) {
                return null;
            }
            String normalized = value.trim().toLowerCase(Locale.ROOT);
            for (Environment environment : values()) {
                if (environment.propertyValue.equals(normalized)) {
                    return environment;
                }
            }
            return null;
        }
    }

    private final boolean enabled;
    private final String environmentName;
    private final String publicKey;
    private final String privateKey;
    private final String eventsSecret;
    private final String integritySecret;
    private final String apiUrl;
    private final String checkoutUrl;

    public WompiProperties(
            @Value("${payments.wompi.enabled:false}") boolean enabled,
            @Value("${payments.wompi.environment:sandbox}") String environmentName,
            @Value("${payments.wompi.public-key:}") String publicKey,
            @Value("${payments.wompi.private-key:}") String privateKey,
            @Value("${payments.wompi.events-secret:}") String eventsSecret,
            @Value("${payments.wompi.integrity-secret:}") String integritySecret,
            @Value("${payments.wompi.api-url:}") String apiUrl,
            @Value("${payments.wompi.checkout-url:https://checkout.wompi.co/p/}") String checkoutUrl) {
        this.enabled = enabled;
        this.environmentName = environmentName;
        this.publicKey = publicKey;
        this.privateKey = privateKey;
        this.eventsSecret = eventsSecret;
        this.integritySecret = integritySecret;
        this.apiUrl = apiUrl;
        this.checkoutUrl = checkoutUrl;
    }

    public boolean enabled() { return enabled; }

    /** The raw configured environment name (may be unknown; the startup validator rejects it when enabled). */
    public String environmentName() { return environmentName; }

    /** @return the configured environment, or null when the name is unknown */
    public Environment environmentOrNull() { return Environment.fromProperty(environmentName); }

    /** @throws IllegalStateException when the configured environment name is unknown */
    public Environment environment() {
        Environment environment = environmentOrNull();
        if (environment == null) {
            throw new IllegalStateException("payments.wompi.environment no es válido");
        }
        return environment;
    }

    public String publicKey() { return publicKey; }

    public String privateKey() { return privateKey; }

    public String eventsSecret() { return eventsSecret; }

    public String integritySecret() { return integritySecret; }

    /** The configured API URL without a trailing slash, or the environment's default when blank. */
    public String apiUrl() {
        String url = apiUrl == null || apiUrl.isBlank() ? environment().defaultApiUrl() : apiUrl.trim();
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    public String checkoutUrl() { return checkoutUrl; }
}
