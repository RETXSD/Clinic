package org.example.clinic.controller;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.example.clinic.entity.CommerceOrderStatus;
import org.example.clinic.service.MidtransGateway;
import org.example.clinic.service.PaymentCallbackAuditService;
import org.example.clinic.service.PaymentCallbackAuditWriter;
import org.example.clinic.service.PaymentOrderService;
import org.example.clinic.config.ClinicTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doThrow;

class PaymentControllerAuditTest {
    private static final String SERVER_KEY = "test-server-secret-key";
    private static final String SIGNATURE = "signature-value-that-must-not-be-logged";
    private static final String BODY = "raw-payment-request-body";

    private final PaymentOrderService paymentOrderService = mock(PaymentOrderService.class);
    private final PaymentCallbackAuditService callbackAuditService = mock(PaymentCallbackAuditService.class);
    private final PaymentController controller = new PaymentController(paymentOrderService, callbackAuditService);
    private final Logger logger = (Logger) LoggerFactory.getLogger(PaymentController.class);
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

    @BeforeEach
    void attachLogger() {
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void detachLogger() {
        logger.detachAppender(appender);
    }

    @Test
    void forgedSignatureLogsOneReasonedWarningAndAuditsWithoutSecrets() {
        var notification = notification();
        when(paymentOrderService.handleNotification(notification)).thenThrow(
                new PaymentOrderService.NotificationSecurityException(
                        PaymentOrderService.NotificationRejectionReason.INVALID_SIGNATURE,
                        PaymentOrderService.NotificationAuditOutcome.REJECTED_SIGNATURE,
                        false, "Invalid Midtrans notification signature."));

        var response = controller.notification(notification, request());

        assertThat(response.getStatusCode().value()).isEqualTo(400);
        assertThat(appender.list).hasSize(1);
        assertThat(appender.list.getFirst().getLevel()).isEqualTo(Level.WARN);
        assertThat(appender.list.getFirst().getFormattedMessage()).contains("reason=INVALID_SIGNATURE", "CL-audit-test");
        assertNoSecretsInLogs();
        verify(callbackAuditService).recordSafely("CL-audit-test", "settlement", "200", false,
                "REJECTED_SIGNATURE", "192.0.2.19");
    }

    @Test
    void duplicateNotificationLogsInfoAndIsRecordedAsDuplicate() {
        var notification = notification();
        when(paymentOrderService.handleNotification(notification)).thenReturn(new PaymentOrderService.NotificationResult(
                PaymentOrderService.NotificationDisposition.DUPLICATE, "settlement", CommerceOrderStatus.PAID));

        var response = controller.notification(notification, request());

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(appender.list).hasSize(1);
        assertThat(appender.list.getFirst().getLevel()).isEqualTo(Level.INFO);
        assertThat(appender.list.getFirst().getFormattedMessage()).contains("orderStatus=PAID", "duplicate");
        verify(callbackAuditService).recordSafely("CL-audit-test", "settlement", "200", true,
                "DUPLICATE", "192.0.2.19");
        assertNoSecretsInLogs();
    }

    @Test
    void acceptedNotificationIsRecordedWithValidSignature() {
        var notification = notification();
        when(paymentOrderService.handleNotification(notification)).thenReturn(new PaymentOrderService.NotificationResult(
                PaymentOrderService.NotificationDisposition.ACCEPTED, "settlement", CommerceOrderStatus.PAID));

        var response = controller.notification(notification, request());

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(appender.list).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.INFO);
            assertThat(event.getFormattedMessage()).contains("orderStatus=PAID");
        });
        verify(callbackAuditService).recordSafely("CL-audit-test", "settlement", "200", true,
                "ACCEPTED", "192.0.2.19");
        assertNoSecretsInLogs();
    }

    @Test
    void rejectionAndGatewayFailureLogsNeverIncludeConfiguredSecretsOrRequestBody() {
        var notification = notification();
        when(paymentOrderService.handleNotification(notification)).thenThrow(
                new PaymentOrderService.NotificationSecurityException(
                        PaymentOrderService.NotificationRejectionReason.AMOUNT_MISMATCH,
                        PaymentOrderService.NotificationAuditOutcome.REJECTED_AMOUNT,
                        true, "amount mismatch"),
                new PaymentOrderService.NotificationSecurityException(
                        PaymentOrderService.NotificationRejectionReason.BAD_STATUS_CODE,
                        PaymentOrderService.NotificationAuditOutcome.REJECTED_VERIFICATION,
                        true, "verified status code mismatch"),
                new PaymentOrderService.UnknownNotificationOrderException("unknown"),
                new MidtransGateway.MidtransException("gateway unavailable"));

        assertThat(controller.notification(notification, request()).getStatusCode().value()).isEqualTo(400);
        assertThat(controller.notification(notification, request()).getStatusCode().value()).isEqualTo(400);
        assertThat(controller.notification(notification, request()).getStatusCode().value()).isEqualTo(400);
        assertThat(controller.notification(notification, request()).getStatusCode().value()).isEqualTo(503);

        assertThat(appender.list).extracting(ILoggingEvent::getFormattedMessage)
                .anySatisfy(message -> assertThat(message).contains("reason=AMOUNT_MISMATCH"))
                .anySatisfy(message -> assertThat(message).contains("reason=UNKNOWN_ORDER"));
        verify(callbackAuditService).recordSafely("CL-audit-test", "settlement", "200", true,
                "REJECTED_AMOUNT", "192.0.2.19");
        verify(callbackAuditService).recordSafely("CL-audit-test", "settlement", "200", true,
                "REJECTED_VERIFICATION", "192.0.2.19");
        verify(callbackAuditService).recordSafely("CL-audit-test", "settlement", "200", true,
                "REJECTED_UNKNOWN_ORDER", "192.0.2.19");
        verify(callbackAuditService).recordSafely("CL-audit-test", "settlement", "200", true,
                "ERROR", "192.0.2.19");
        assertNoSecretsInLogs();
    }

    @Test
    void auditStorageFailureDoesNotChangeWebhookResponse() {
        var notification = notification();
        when(paymentOrderService.handleNotification(notification)).thenReturn(new PaymentOrderService.NotificationResult(
                PaymentOrderService.NotificationDisposition.ACCEPTED, "settlement", CommerceOrderStatus.PAID));
        PaymentCallbackAuditWriter writer = mock(PaymentCallbackAuditWriter.class);
        doThrow(new IllegalStateException("storage unavailable")).when(writer).write(any());
        PaymentController auditFailureController = new PaymentController(paymentOrderService,
                new PaymentCallbackAuditService(writer, mock(ClinicTime.class)));

        var response = auditFailureController.notification(notification, request());

        assertThat(response.getStatusCode().value()).isEqualTo(200);
    }

    private void assertNoSecretsInLogs() {
        String logs = appender.list.stream().map(ILoggingEvent::getFormattedMessage)
                .reduce("", (first, second) -> first + "\n" + second);
        assertThat(logs).doesNotContain(SERVER_KEY, SIGNATURE, "Authorization", BODY);
    }

    private static MockHttpServletRequest request() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("192.0.2.19");
        return request;
    }

    private static PaymentOrderService.MidtransNotification notification() {
        return new PaymentOrderService.MidtransNotification("CL-audit-test", "200", "75.00",
                SIGNATURE, "settlement", "transaction-id", "credit_card", "accept");
    }
}
