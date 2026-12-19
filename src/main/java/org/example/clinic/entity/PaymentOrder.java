package org.example.clinic.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PaymentOrder {
    private Integer id;
    private String orderCode;
    private Integer patientId;
    private String patientName;
    private CommerceOrderType orderType;
    private Integer referenceId;
    private String description;
    private BigDecimal totalAmount;
    private CommerceOrderStatus status;
    private RefundStatus refundStatus;
    private LocalDateTime refundRequestedAt;
    private LocalDateTime refundedAt;
    private LocalDateTime createdAt;
    private LocalDateTime paidAt;
    private List<PaymentOrderItem> items;
    private PaymentAttempt latestAttempt;

    public boolean isPaidInCash() {
        return status == CommerceOrderStatus.PAID && latestAttempt != null
                && "cash".equals(latestAttempt.getPaymentType());
    }
}
