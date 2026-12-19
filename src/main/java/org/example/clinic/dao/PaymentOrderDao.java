package org.example.clinic.dao;

import org.example.clinic.entity.PaymentAttempt;
import org.example.clinic.entity.PaymentOrder;
import org.example.clinic.entity.PaymentOrderItem;
import org.example.clinic.entity.PaymentAttemptStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface PaymentOrderDao {
    PaymentOrder saveOrder(PaymentOrder order);
    void saveItem(PaymentOrderItem item);
    PaymentAttempt saveAttempt(PaymentAttempt attempt);
    void updateAttemptCheckout(PaymentAttempt attempt);
    Optional<PaymentOrder> findById(Integer id);
    Optional<PaymentOrder> lockById(Integer id);
    Optional<PaymentOrder> findByGatewayOrderId(String gatewayOrderId);
    List<PaymentOrder> findByPatientId(Integer patientId);
    List<PaymentOrder> findAll();
    List<Integer> findUnpaidOrderIdsOlderThan(int minutes);
    boolean isOrderOlderThan(Integer orderId, int minutes);
    boolean isLatestAttemptOlderThan(Integer orderId, int minutes);
    Optional<PaymentOrder> findByReference(String type, Integer referenceId);
    Optional<PaymentOrder> lockByReference(String type, Integer referenceId);
    List<PaymentOrderItem> findItems(Integer orderId);
    Optional<PaymentAttempt> findLatestAttempt(Integer orderId);
    boolean hasUnresolvedPaymentAttempt(Integer orderId);
    Optional<PaymentAttempt> findAttemptByGatewayOrderId(String gatewayOrderId);
    void updateAttemptStatus(Integer attemptId, PaymentAttemptStatus status, String transactionId,
                             String paymentType, BigDecimal grossAmount, boolean paid);
    void updateOrderStatus(Integer orderId, String status, boolean paid);
    boolean markRefundRequested(Integer orderId, LocalDateTime requestedAt);
    boolean markRefunded(Integer orderId, LocalDateTime refundedAt);
    void markItemStockReserved(Integer itemId, boolean reserved);
    List<PaymentOrderItem> findReservedMedicineItems(Integer orderId);
}
