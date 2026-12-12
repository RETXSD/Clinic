package org.example.clinic.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;

class PaymentExpirySettingsTest {
    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(PaymentExpiryConfig.class);

    @Test
    void invalidExpiryMinutesFailsWhenApplicationContextStarts() {
        contextRunner.withPropertyValues("clinic.payments.expiry-minutes=0")
                .run(context -> assertThat(context.getStartupFailure())
                        .hasRootCauseInstanceOf(IllegalArgumentException.class));
    }

    @Configuration(proxyBeanMethods = false)
    @Import(PaymentExpirySettings.class)
    static class PaymentExpiryConfig {}
}
