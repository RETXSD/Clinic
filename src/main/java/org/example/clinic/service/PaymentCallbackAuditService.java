package org.example.clinic.service;

import org.example.clinic.config.ClinicTime;
import org.example.clinic.entity.PaymentCallback;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class PaymentCallbackAuditService {
    private static final Logger logger = LoggerFactory.getLogger(PaymentCallbackAuditService.class);

    private final PaymentCallbackAuditWriter writer;
    private final ClinicTime clinicTime;

    public PaymentCallbackAuditService(PaymentCallbackAuditWriter writer, ClinicTime clinicTime) {
        this.writer = writer;
        this.clinicTime = clinicTime;
    }

    public void recordSafely(String gatewayOrderId, String transactionStatus, String statusCode,
                             boolean signatureValid, String outcome, String remoteAddr) {
        try {
            PaymentCallback callback = new PaymentCallback(null, clinicTime.nowDateTime(),
                    truncate(gatewayOrderId, 64), truncate(transactionStatus, 30), truncate(statusCode, 10),
                    signatureValid, truncate(outcome, 30), truncate(remoteAddr, 45));
            writer.write(callback);
        } catch (RuntimeException exception) {
            logger.error("Payment callback audit write failed ({})", exception.getClass().getSimpleName());
        }
    }

    private static String truncate(String value, int maximumLength) {
        if (value == null) return null;
        String safe = value.replace('\r', ' ').replace('\n', ' ');
        return safe.length() <= maximumLength ? safe : safe.substring(0, maximumLength);
    }
}
