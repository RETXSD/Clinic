package org.example.clinic.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PaymentAttempt {
    private Integer id;
    private Integer orderId;
    private String gatewayOrderId;
    private String snapToken;
    private String redirectUrl;
    private PaymentAttemptStatus status;
    private String gatewayTransactionId;
    private String paymentType;
    private BigDecimal grossAmount;
    private LocalDateTime createdAt;
    private LocalDateTime paidAt;
}
