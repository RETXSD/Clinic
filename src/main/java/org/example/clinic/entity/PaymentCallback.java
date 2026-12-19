package org.example.clinic.entity;

import java.time.LocalDateTime;

public record PaymentCallback(
        Integer id,
        LocalDateTime receivedAt,
        String gatewayOrderId,
        String transactionStatus,
        String statusCode,
        boolean signatureValid,
        String outcome,
        String remoteAddr) {}
