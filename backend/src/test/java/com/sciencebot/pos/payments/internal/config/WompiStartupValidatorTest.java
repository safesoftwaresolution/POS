package com.sciencebot.pos.payments.internal.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class WompiStartupValidatorTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(WompiProperties.class, WompiStartupValidator.class);

    private static final String[] SANDBOX_KEYS = {
            "payments.wompi.public-key=pub_test_abc", "payments.wompi.private-key=prv_test_abc",
            "payments.wompi.events-secret=test_events_abc", "payments.wompi.integrity-secret=test_integrity_abc"};

    @Test
    void disabled_startsWithoutAnyKey() {
        runner.withPropertyValues("payments.wompi.enabled=false").run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void enabledWithSandboxKeys_starts() {
        runner.withPropertyValues("payments.wompi.enabled=true", "payments.wompi.environment=sandbox")
                .withPropertyValues(SANDBOX_KEYS)
                .run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void enabledWithProductionKeys_starts() {
        runner.withPropertyValues("payments.wompi.enabled=true", "payments.wompi.environment=production",
                        "payments.wompi.public-key=pub_prod_abc", "payments.wompi.private-key=prv_prod_abc",
                        "payments.wompi.events-secret=prod_events_abc",
                        "payments.wompi.integrity-secret=prod_integrity_abc")
                .run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void enabledWithAMissingKey_failsNamingTheProperty() {
        runner.withPropertyValues("payments.wompi.enabled=true", "payments.wompi.public-key=pub_test_abc",
                        "payments.wompi.private-key=prv_test_abc", "payments.wompi.events-secret=test_events_abc")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure()).rootCause()
                            .hasMessageContaining("payments.wompi.integrity-secret");
                });
    }

    @Test
    void enabledWithAProductionKeyInSandbox_failsNamingThePropertyButNeverTheValue() {
        runner.withPropertyValues("payments.wompi.enabled=true", "payments.wompi.environment=sandbox",
                        "payments.wompi.public-key=pub_prod_SECRETVALUE", "payments.wompi.private-key=prv_test_abc",
                        "payments.wompi.events-secret=test_events_abc",
                        "payments.wompi.integrity-secret=test_integrity_abc")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure()).rootCause()
                            .hasMessageContaining("payments.wompi.public-key")
                            .hasMessageContaining("pub_test_")
                            .message().doesNotContain("SECRETVALUE");
                });
    }

    @Test
    void enabledWithAnUnknownEnvironment_fails() {
        runner.withPropertyValues("payments.wompi.enabled=true", "payments.wompi.environment=staging")
                .withPropertyValues(SANDBOX_KEYS)
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure()).rootCause()
                            .hasMessageContaining("payments.wompi.environment");
                });
    }

    @Test
    void apiUrlDefaultsByEnvironment_andAnExplicitOneWins() {
        runner.withPropertyValues("payments.wompi.environment=production").run(context ->
                assertThat(context.getBean(WompiProperties.class).apiUrl()).isEqualTo("https://production.wompi.co/v1"));
        runner.withPropertyValues("payments.wompi.environment=sandbox").run(context ->
                assertThat(context.getBean(WompiProperties.class).apiUrl()).isEqualTo("https://sandbox.wompi.co/v1"));
        runner.withPropertyValues("payments.wompi.api-url=https://example.test/v1/").run(context ->
                assertThat(context.getBean(WompiProperties.class).apiUrl()).isEqualTo("https://example.test/v1"));
    }
}
