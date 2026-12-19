package org.example.clinic.ui;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;

import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "clinic.payments.cleanup-initial-delay-ms=2147483647")
class SandboxPaymentNoticeTemplateTest {
    @Autowired
    private SpringTemplateEngine templateEngine;

    @Test
    void showsNoticeOnlyWhenTheControllerModelSelectsSandboxMode() {
        Context sandbox = new Context(Locale.ENGLISH);
        sandbox.setVariable("sandboxPayments", true);
        String sandboxHtml = templateEngine.process("patient/fragments/sandbox-payment-notice", sandbox);

        Context production = new Context(Locale.ENGLISH);
        production.setVariable("sandboxPayments", false);
        String productionHtml = templateEngine.process("patient/fragments/sandbox-payment-notice", production);

        assertThat(sandboxHtml).contains("Sandbox payments: no real money is charged");
        assertThat(productionHtml).doesNotContain("Sandbox payments: no real money is charged");
    }
}
