package com.sciencebot.pos.payments.internal.config;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Fails the startup when online payments are enabled with an unknown environment, an empty key or a key of the other
 * environment. A typo in the deploy environment shows up when deploying, not with the first customer's payment.
 * The messages name the property, never its value.
 */
@Component
class WompiStartupValidator {

    private static final Logger log = LoggerFactory.getLogger(WompiStartupValidator.class);

    private final WompiProperties properties;

    WompiStartupValidator(WompiProperties properties) {
        this.properties = properties;
    }

    @PostConstruct
    void validate() {
        if (!properties.enabled()) {
            return;
        }
        WompiProperties.Environment environment = properties.environmentOrNull();
        if (environment == null) {
            throw new IllegalStateException("payments.wompi.environment tiene un valor desconocido. "
                    + "Usa 'sandbox' o 'production' en WOMPI_ENVIRONMENT.");
        }
        check("payments.wompi.public-key", "WOMPI_PUBLIC_KEY", properties.publicKey(),
                environment.publicKeyPrefix(), environment);
        check("payments.wompi.private-key", "WOMPI_PRIVATE_KEY", properties.privateKey(),
                environment.privateKeyPrefix(), environment);
        check("payments.wompi.events-secret", "WOMPI_EVENTS_SECRET", properties.eventsSecret(),
                environment.eventsSecretPrefix(), environment);
        check("payments.wompi.integrity-secret", "WOMPI_INTEGRITY_SECRET", properties.integritySecret(),
                environment.integritySecretPrefix(), environment);
        log.info("Pagos en línea con Wompi activos (ambiente: {})", environment.propertyValue());
    }

    private static void check(String property, String variable, String value, String prefix,
                              WompiProperties.Environment environment) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(property + " está vacía con payments.wompi.enabled=true. Define "
                    + variable + ".");
        }
        if (!value.startsWith(prefix)) {
            throw new IllegalStateException(property + " no corresponde al ambiente '" + environment.propertyValue()
                    + "': debe empezar por '" + prefix + "'. Revisa " + variable + " y WOMPI_ENVIRONMENT.");
        }
    }
}
