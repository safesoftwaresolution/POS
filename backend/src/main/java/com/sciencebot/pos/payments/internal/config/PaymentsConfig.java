package com.sciencebot.pos.payments.internal.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/** Shared infrastructure of the module. */
@Configuration
class PaymentsConfig {

    /** One clock for every timestamp, so tests can freeze time. Another module's Clock bean wins over this one. */
    @Bean
    @ConditionalOnMissingBean(Clock.class)
    Clock paymentsClock() {
        return Clock.systemDefaultZone();
    }
}
