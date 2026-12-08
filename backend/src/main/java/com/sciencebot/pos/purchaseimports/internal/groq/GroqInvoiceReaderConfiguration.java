package com.sciencebot.pos.purchaseimports.internal.groq;

import com.sciencebot.pos.config.http.OutboundHttp;
import com.sciencebot.pos.purchaseimports.internal.ports.InvoiceReader;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "purchase-imports.enabled", havingValue = "true")
class GroqInvoiceReaderConfiguration {
    /** Reading a long receipt with a vision model takes much longer than a chat completion. */
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(90);

    @Bean
    @ConditionalOnMissingBean(InvoiceReader.class)
    InvoiceReader groqInvoiceReader(@Value("${purchase-imports.groq.api-key:}") String apiKey,
            @Value("${purchase-imports.groq.model:qwen/qwen3.8-27b}") String model) {
        return new GroqInvoiceReader(OutboundHttp.noRedirectsRestClient(READ_TIMEOUT), apiKey, model);
    }
}
