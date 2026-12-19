package org.example.clinic.controller;

import jakarta.servlet.http.HttpServletRequest;
import org.example.clinic.service.MidtransGateway;
import org.example.clinic.service.PaymentCallbackAuditService;
import org.example.clinic.service.PaymentOrderService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.client.RestClientException;

@RestController
@RequestMapping("/api/midtrans")
public class PaymentController {
    private static final Logger logger = LoggerFactory.getLogger(PaymentController.class);

    private final PaymentOrderService paymentOrderService;
    private final PaymentCallbackAuditService callbackAuditService;

    public PaymentController(PaymentOrderService paymentOrderService,
                             PaymentCallbackAuditService callbackAuditService) {
        this.paymentOrderService = paymentOrderService;
        this.callbackAuditService = callbackAuditService;
    }

    @PostMapping("/notifications")
    public ResponseEntity<String> notification(@RequestBody PaymentOrderService.MidtransNotification notification,
                                               HttpServletRequest request) {
        String orderId = notification == null ? null : notification.orderId();
        String remoteAddr = safeValue(request.getRemoteAddr(), 45);
        try {
            PaymentOrderService.NotificationResult result = paymentOrderService.handleNotification(notification);
            String transactionStatus = result.transactionStatus();
            String outcome = result.disposition() == PaymentOrderService.NotificationDisposition.DUPLICATE
                    ? "DUPLICATE" : "ACCEPTED";
            callbackAuditService.recordSafely(orderId, notification.transactionStatus(), notification.statusCode(),
                    true, outcome, remoteAddr);
            if (result.disposition() == PaymentOrderService.NotificationDisposition.DUPLICATE) {
                logger.info("Midtrans notification accepted orderId={} transaction_status={} orderStatus={} duplicate",
                        safeValue(orderId, 64), safeValue(transactionStatus, 30), result.orderStatus());
            } else {
                logger.info("Midtrans notification accepted orderId={} transaction_status={} orderStatus={}",
                        safeValue(orderId, 64), safeValue(transactionStatus, 30), result.orderStatus());
            }
            return ResponseEntity.ok("OK");
        } catch (PaymentOrderService.NotificationSecurityException rejection) {
            logger.warn("Midtrans notification rejected reason={} orderId={} remoteAddr={}", rejection.reason(),
                    safeValue(orderId, 64), remoteAddr);
            callbackAuditService.recordSafely(orderId, notification == null ? null : notification.transactionStatus(),
                    notification == null ? null : notification.statusCode(), rejection.signatureValid(),
                    rejection.auditOutcome().name(), remoteAddr);
            return ResponseEntity.badRequest().body("Invalid payment notification");
        } catch (PaymentOrderService.UnknownNotificationOrderException rejection) {
            logger.warn("Midtrans notification rejected reason={} orderId={} remoteAddr={}", rejection.reason(),
                    safeValue(orderId, 64), remoteAddr);
            callbackAuditService.recordSafely(orderId, notification == null ? null : notification.transactionStatus(),
                    notification == null ? null : notification.statusCode(), rejection.signatureValid(),
                    rejection.auditOutcome().name(), remoteAddr);
            return ResponseEntity.badRequest().body("Invalid payment notification");
        } catch (SecurityException e) {
            logger.warn("Midtrans notification rejected reason=MALFORMED orderId={} remoteAddr={}",
                    safeValue(orderId, 64), remoteAddr);
            recordError(notification, orderId, false, remoteAddr);
            return ResponseEntity.badRequest().body("Invalid payment notification");
        } catch (IllegalArgumentException e) {
            logger.warn("Midtrans notification rejected reason=MALFORMED orderId={} remoteAddr={}",
                    safeValue(orderId, 64), remoteAddr);
            recordError(notification, orderId, true, remoteAddr);
            return ResponseEntity.badRequest().body("Invalid payment notification");
        } catch (MidtransGateway.MidtransNotConfiguredException e) {
            logger.error("Midtrans notification failed ({})", e.getClass().getSimpleName());
            recordError(notification, orderId, false, remoteAddr);
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body("Payment notification processing failed");
        } catch (MidtransGateway.MidtransException e) {
            recordError(notification, orderId, true, remoteAddr);
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body("Payment notification processing failed");
        } catch (RestClientException e) {
            logger.error("Midtrans call getTransactionStatus failed ({})", e.getClass().getSimpleName());
            recordError(notification, orderId, true, remoteAddr);
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body("Payment status verification temporarily unavailable");
        } catch (Exception e) {
            logger.error("Midtrans notification processing failed ({})", e.getClass().getSimpleName());
            recordError(notification, orderId, true, remoteAddr);
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body("Payment notification processing failed");
        }
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<String> malformedRequest(HttpMessageNotReadableException exception,
                                                   HttpServletRequest request) {
        String remoteAddr = safeValue(request.getRemoteAddr(), 45);
        logger.warn("Midtrans notification rejected reason=MALFORMED orderId=null remoteAddr={}", remoteAddr);
        callbackAuditService.recordSafely(null, null, null, false, "ERROR", remoteAddr);
        return ResponseEntity.badRequest().body("Invalid payment notification");
    }

    private void recordError(PaymentOrderService.MidtransNotification notification, String orderId,
                             boolean signatureValid, String remoteAddr) {
        callbackAuditService.recordSafely(orderId, notification == null ? null : notification.transactionStatus(),
                notification == null ? null : notification.statusCode(), signatureValid, "ERROR", remoteAddr);
    }

    private static String safeValue(String value, int maximumLength) {
        if (value == null) return "null";
        String safe = value.replace('\r', ' ').replace('\n', ' ');
        return safe.length() <= maximumLength ? safe : safe.substring(0, maximumLength);
    }
}
