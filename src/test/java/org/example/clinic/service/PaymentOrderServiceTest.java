package org.example.clinic.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.clinic.config.PaymentExpirySettings;
import org.example.clinic.dao.MedicalRecordDao;
import org.example.clinic.dao.MedicineDao;
import org.example.clinic.dao.PaymentOrderDao;
import org.example.clinic.dao.PrescriptionDao;
import org.example.clinic.dao.PrescriptionItemDao;
import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.AppointmentStatus;
import org.example.clinic.entity.CommerceOrderStatus;
import org.example.clinic.entity.CommerceOrderType;
import org.example.clinic.entity.PaymentAttempt;
import org.example.clinic.entity.PaymentAttemptStatus;
import org.example.clinic.entity.PaymentOrder;
import org.example.clinic.entity.PaymentOrderItem;
import org.example.clinic.entity.Prescription;
import org.example.clinic.entity.PrescriptionStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.any;

@ExtendWith(MockitoExtension.class)
class PaymentOrderServiceTest {

    private static final String GATEWAY_ORDER_ID = "CL-test-order";
    private static final BigDecimal AMOUNT = new BigDecimal("75000.00");

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Mock
    private PaymentOrderDao orderDao;
    @Mock
    private AppointmentService appointmentService;
    @Mock
    private AppointmentChangeService appointmentChangeService;
    @Mock
    private MedicalRecordDao medicalRecordDao;
    @Mock
    private PrescriptionDao prescriptionDao;
    @Mock
    private PrescriptionItemDao prescriptionItemDao;
    @Mock
    private MedicineDao medicineDao;
    @Mock
    private UserService userService;
    @Mock
    private QueueService queueService;
    @Mock
    private MidtransGateway midtrans;
    @Mock
    private PaymentExpirySettings expirySettings;

    @InjectMocks
    private PaymentOrderService paymentOrderService;

    @Test
    void cashCompletionUsesTheInvoiceAmountAndConsumesStockOnceUnderTheOrderLock() {
        PaymentOrder invoice = prescriptionInvoice(CommerceOrderStatus.UNPAID);
        when(orderDao.lockByReference("PRESCRIPTION", 42)).thenReturn(
                Optional.of(invoice), Optional.of(prescriptionInvoice(CommerceOrderStatus.PAID)));
        when(prescriptionDao.findById(42)).thenReturn(Optional.of(readyPrescription()));
        PaymentOrderItem medicine = PaymentOrderItem.builder().id(6).medicineId(8).quantity(2).build();
        when(orderDao.findItems(1)).thenReturn(List.of(medicine));
        when(medicineDao.reserveStock(8, 2)).thenReturn(true);
        when(orderDao.findReservedMedicineItems(1)).thenReturn(List.of(medicine));
        when(orderDao.saveAttempt(any(PaymentAttempt.class))).thenAnswer(invocation -> {
            PaymentAttempt cash = invocation.getArgument(0);
            assertThat(cash.getOrderId()).isEqualTo(1);
            assertThat(cash.getGatewayOrderId()).isEqualTo("CASH-1");
            cash.setId(11);
            return cash;
        });

        paymentOrderService.completePrescriptionWithCash(42, 7);
        assertThatThrownBy(() -> paymentOrderService.completePrescriptionWithCash(42, 7))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("already been paid");

        InOrder writes = inOrder(orderDao, medicineDao, prescriptionDao);
        writes.verify(orderDao).lockByReference("PRESCRIPTION", 42);
        writes.verify(orderDao).hasUnresolvedPaymentAttempt(1);
        writes.verify(medicineDao).reserveStock(8, 2);
        writes.verify(medicineDao).consumeReservedStock(8, 2);
        writes.verify(orderDao).markItemStockReserved(6, false);
        writes.verify(orderDao).updateAttemptStatus(11, PaymentAttemptStatus.PAID, null, "cash", AMOUNT, true);
        writes.verify(orderDao).updateOrderStatus(1, "PAID", true);
        writes.verify(prescriptionDao).updateStatus(42, PrescriptionStatus.DISPENSED, 7);
        verifyNoInteractions(midtrans);
    }

    @Test
    void cashCompletionRejectsAnUnresolvedOnlinePayment() {
        when(orderDao.lockByReference("PRESCRIPTION", 42))
                .thenReturn(Optional.of(prescriptionInvoice(CommerceOrderStatus.UNPAID)));
        when(prescriptionDao.findById(42)).thenReturn(Optional.of(readyPrescription()));
        when(orderDao.hasUnresolvedPaymentAttempt(1)).thenReturn(true);

        assertThatThrownBy(() -> paymentOrderService.completePrescriptionWithCash(42, 7))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("online payment is still active");
        verify(orderDao, never()).saveAttempt(any());
        verify(orderDao, never()).updateOrderStatus(1, "PAID", true);
        verifyNoInteractions(medicineDao, midtrans);
    }

    @Test
    void cashCompletionDoesNotMarkAnInvoicePaidIfStockCannotBeReserved() {
        when(orderDao.lockByReference("PRESCRIPTION", 42))
                .thenReturn(Optional.of(prescriptionInvoice(CommerceOrderStatus.UNPAID)));
        when(prescriptionDao.findById(42)).thenReturn(Optional.of(readyPrescription()));
        when(orderDao.findItems(1)).thenReturn(List.of(PaymentOrderItem.builder()
                .medicineId(8).quantity(2).itemName("Paracetamol").build()));

        assertThatThrownBy(() -> paymentOrderService.completePrescriptionWithCash(42, 7))
                .isInstanceOf(IllegalStateException.class).hasMessage("Insufficient stock for Paracetamol.");
        verify(orderDao, never()).saveAttempt(any());
        verify(prescriptionDao, never()).updateStatus(42, PrescriptionStatus.DISPENSED, 7);
    }

    private PaymentOrder prescriptionInvoice(CommerceOrderStatus status) {
        return PaymentOrder.builder().id(1).orderType(CommerceOrderType.PRESCRIPTION)
                .referenceId(42).status(status).totalAmount(AMOUNT).build();
    }

    private Prescription readyPrescription() {
        return Prescription.builder().id(42).status(PrescriptionStatus.READY_FOR_PAYMENT).build();
    }

    @Test
    void cleanupSkipsAnOrderThatIsNoLongerStaleAfterLocking() {
        when(expirySettings.minutes()).thenReturn(60);
        when(orderDao.findUnpaidOrderIdsOlderThan(60)).thenReturn(List.of(1));
        when(orderDao.lockById(1)).thenReturn(Optional.of(order(CommerceOrderStatus.UNPAID)));
        when(orderDao.isOrderOlderThan(1, 60)).thenReturn(false);

        paymentOrderService.cleanupExpiredUnpaidOrders();

        verify(orderDao).isOrderOlderThan(1, 60);
        verify(orderDao, never()).findLatestAttempt(1);
        verify(orderDao, never()).findAll();
        verify(orderDao, never()).updateOrderStatus(1, CommerceOrderStatus.CANCELLED.name(), false);
    }

    @Test
    void cleanupCancelsStaleAppointmentOrderWithoutAttempt() {
        when(expirySettings.minutes()).thenReturn(60);
        when(orderDao.findUnpaidOrderIdsOlderThan(60)).thenReturn(List.of(1));
        when(orderDao.lockById(1)).thenReturn(Optional.of(order(CommerceOrderStatus.UNPAID)));
        when(orderDao.isOrderOlderThan(1, 60)).thenReturn(true);
        when(orderDao.findLatestAttempt(1)).thenReturn(Optional.empty());
        when(appointmentService.findById(42)).thenReturn(Optional.of(awaitingPaymentAppointment()));

        paymentOrderService.cleanupExpiredUnpaidOrders();

        verify(appointmentChangeService).cancel(42, new Actor(Actor.Role.SYSTEM, null), "Payment expired or failed");
        verify(midtrans, never()).getTransactionStatus(anyString());
    }

    @Test
    void cleanupChecksMidtransBeforeCancellingAStalePendingAttempt() throws Exception {
        when(expirySettings.minutes()).thenReturn(60);
        when(orderDao.findUnpaidOrderIdsOlderThan(60)).thenReturn(List.of(1));
        PaymentOrder unpaidOrder = order(CommerceOrderStatus.UNPAID);
        when(orderDao.lockById(1)).thenReturn(Optional.of(unpaidOrder), Optional.of(unpaidOrder),
                Optional.of(order(CommerceOrderStatus.CANCELLED)));
        when(orderDao.isOrderOlderThan(1, 60)).thenReturn(true);
        PaymentAttempt pendingAttempt = attempt(PaymentAttemptStatus.PENDING);
        pendingAttempt.setCreatedAt(LocalDateTime.of(2026, 1, 1, 0, 0));
        when(orderDao.findLatestAttempt(1)).thenReturn(Optional.of(pendingAttempt), Optional.of(pendingAttempt));
        when(orderDao.isLatestAttemptOlderThan(1, 60)).thenReturn(true);
        when(midtrans.isConfigured()).thenReturn(true);
        when(midtrans.getTransactionStatus(GATEWAY_ORDER_ID)).thenReturn(statusResponse(
                GATEWAY_ORDER_ID, "407", "75000.00", "expire"));
        when(appointmentService.findById(42)).thenReturn(Optional.of(awaitingPaymentAppointment()));

        paymentOrderService.cleanupExpiredUnpaidOrders();

        InOrder calls = inOrder(midtrans, orderDao);
        calls.verify(midtrans).getTransactionStatus(GATEWAY_ORDER_ID);
        verify(appointmentChangeService).cancel(42, new Actor(Actor.Role.SYSTEM, null), "Payment expired or failed");
        verify(orderDao).isLatestAttemptOlderThan(1, 60);
    }

    @Test
    void rejectsInvalidSignatureBeforeLookingUpOrder() {
        when(midtrans.verifySignature(GATEWAY_ORDER_ID, "200", "75000.00", "bad-signature"))
                .thenReturn(false);

        assertThatThrownBy(() -> paymentOrderService.handleNotification(notification("75000.00", "bad-signature")))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Invalid Midtrans notification signature");

        verify(orderDao, never()).findByGatewayOrderId(GATEWAY_ORDER_ID);
    }

    @Test
    void rejectsUnknownOrder() {
        when(midtrans.verifySignature(GATEWAY_ORDER_ID, "200", "75000.00", "valid"))
                .thenReturn(true);
        when(orderDao.findByGatewayOrderId(GATEWAY_ORDER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> paymentOrderService.handleNotification(notification("75000.00", "valid")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unknown Midtrans order");

        verify(orderDao, never()).findAttemptByGatewayOrderId(GATEWAY_ORDER_ID);
        verify(midtrans, never()).getTransactionStatus(GATEWAY_ORDER_ID);
    }

    @Test
    void rejectsUnknownAttempt() {
        when(midtrans.verifySignature(GATEWAY_ORDER_ID, "200", "75000.00", "valid"))
                .thenReturn(true);
        when(orderDao.findByGatewayOrderId(GATEWAY_ORDER_ID)).thenReturn(Optional.of(order(CommerceOrderStatus.UNPAID)));
        when(orderDao.findAttemptByGatewayOrderId(GATEWAY_ORDER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> paymentOrderService.handleNotification(notification("75000.00", "valid")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unknown payment attempt");

        verify(midtrans, never()).getTransactionStatus(GATEWAY_ORDER_ID);
    }

    @Test
    void rejectsNotificationAmountMismatch() {
        when(midtrans.verifySignature(GATEWAY_ORDER_ID, "200", "75001.00", "valid"))
                .thenReturn(true);
        when(orderDao.findByGatewayOrderId(GATEWAY_ORDER_ID)).thenReturn(Optional.of(order(CommerceOrderStatus.UNPAID)));
        when(orderDao.findAttemptByGatewayOrderId(GATEWAY_ORDER_ID)).thenReturn(Optional.of(attempt(PaymentAttemptStatus.CREATED)));

        assertThatThrownBy(() -> paymentOrderService.handleNotification(notification("75001.00", "valid")))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("amount does not match");

        verify(midtrans, never()).getTransactionStatus(GATEWAY_ORDER_ID);
    }

    @ParameterizedTest
    @ValueSource(strings = {"500", "404", ""})
    void rejectsVerifiedStatusCodeMismatch(String statusCode) throws Exception {
        stubValidNotification("75000.00", "valid");
        when(midtrans.getTransactionStatus(GATEWAY_ORDER_ID))
                .thenReturn(statusResponse(GATEWAY_ORDER_ID, statusCode, "75000.00", "settlement"));

        assertThatThrownBy(() -> paymentOrderService.handleNotification(notification("75000.00", "valid")))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("status does not match");

        verify(orderDao, never()).lockById(1);
    }

    @Test
    void pendingStatusCodeKeepsAttemptPending() throws Exception {
        stubValidNotification("75000.00", "valid");
        when(midtrans.getTransactionStatus(GATEWAY_ORDER_ID)).thenReturn(statusResponse(
                GATEWAY_ORDER_ID, "201", "75000.00", "pending"));
        when(orderDao.lockById(1)).thenReturn(Optional.of(order(CommerceOrderStatus.UNPAID)));

        paymentOrderService.handleNotification(notification("75000.00", "valid"));

        verify(orderDao).updateAttemptStatus(8, PaymentAttemptStatus.PENDING,
                "tx-123", "credit_card", AMOUNT, false);
        verify(orderDao, never()).updateOrderStatus(1, CommerceOrderStatus.CANCELLED.name(), false);
    }

    @Test
    void expiredStatusMarksAttemptExpiredAndHandlesTerminalAppointment() throws Exception {
        stubValidNotification("75000.00", "valid");
        when(midtrans.getTransactionStatus(GATEWAY_ORDER_ID)).thenReturn(statusResponse(
                GATEWAY_ORDER_ID, "407", "75000.00", "expire"));
        when(orderDao.lockById(1)).thenReturn(Optional.of(order(CommerceOrderStatus.UNPAID)));
        when(orderDao.findLatestAttempt(1)).thenReturn(Optional.of(attempt(PaymentAttemptStatus.CREATED)));
        when(appointmentService.findById(42)).thenReturn(Optional.of(Appointment.builder()
                .id(42).status(AppointmentStatus.APPROVED_AWAITING_PAYMENT).build()));

        paymentOrderService.handleNotification(notification("75000.00", "valid"));

        verify(orderDao).updateAttemptStatus(8, PaymentAttemptStatus.EXPIRED,
                "tx-123", "credit_card", AMOUNT, false);
        verify(appointmentChangeService).cancel(42, new Actor(Actor.Role.SYSTEM, null), "Payment expired or failed");
    }

    @Test
    void deniedStatusMarksAttemptFailed() throws Exception {
        stubValidNotification("75000.00", "valid");
        when(midtrans.getTransactionStatus(GATEWAY_ORDER_ID)).thenReturn(statusResponse(
                GATEWAY_ORDER_ID, "202", "75000.00", "deny"));
        when(orderDao.lockById(1)).thenReturn(Optional.of(order(CommerceOrderStatus.UNPAID)));
        when(orderDao.findLatestAttempt(1)).thenReturn(Optional.of(attempt(PaymentAttemptStatus.CREATED)));

        paymentOrderService.handleNotification(notification("75000.00", "valid"));

        verify(orderDao).updateAttemptStatus(8, PaymentAttemptStatus.FAILED,
                "tx-123", "credit_card", AMOUNT, false);
        verify(orderDao).updateOrderStatus(1, CommerceOrderStatus.CANCELLED.name(), false);
    }

    @Test
    void refreshStatusAcceptsExpiredTransactionStatusCode() throws Exception {
        when(orderDao.lockById(1)).thenReturn(Optional.of(order(CommerceOrderStatus.UNPAID)));
        when(orderDao.findLatestAttempt(1)).thenReturn(Optional.of(attempt(PaymentAttemptStatus.PENDING)));
        when(midtrans.getTransactionStatus(GATEWAY_ORDER_ID)).thenReturn(statusResponse(
                GATEWAY_ORDER_ID, "407", "75000.00", "expire"));

        assertThatCode(() -> paymentOrderService.refreshStatus(1, 2)).doesNotThrowAnyException();

        verify(orderDao).updateAttemptStatus(8, PaymentAttemptStatus.EXPIRED,
                "tx-123", "credit_card", AMOUNT, false);
        verify(orderDao).updateOrderStatus(1, CommerceOrderStatus.CANCELLED.name(), false);
    }

    @Test
    void rejectsVerifiedGatewayOrderIdMismatch() throws Exception {
        stubValidNotification("75000.00", "valid");
        when(midtrans.getTransactionStatus(GATEWAY_ORDER_ID))
                .thenReturn(statusResponse("different-order", "200", "75000.00", "settlement"));

        assertThatThrownBy(() -> paymentOrderService.handleNotification(notification("75000.00", "valid")))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("status does not match");

        verify(orderDao, never()).lockById(1);
    }

    @Test
    void settlementMarksAttemptAndOrderPaidAndConfirmsAppointment() throws Exception {
        stubValidNotification("75000.00", "valid");
        when(midtrans.getTransactionStatus(GATEWAY_ORDER_ID)).thenReturn(statusResponse(
                GATEWAY_ORDER_ID, "200", "75000.00", "settlement"));
        when(orderDao.lockById(1)).thenReturn(Optional.of(order(CommerceOrderStatus.UNPAID)));
        when(appointmentService.lockById(42)).thenReturn(Optional.of(Appointment.builder().id(42)
                .status(AppointmentStatus.APPROVED_AWAITING_PAYMENT).build()));

        paymentOrderService.handleNotification(notification("75000.00", "valid"));

        verify(orderDao).updateAttemptStatus(8, PaymentAttemptStatus.PAID, "tx-123", "credit_card", AMOUNT, true);
        verify(orderDao).updateOrderStatus(1, CommerceOrderStatus.PAID.name(), true);
        verify(appointmentService).confirm(42);
        InOrder calls = inOrder(orderDao, appointmentService);
        calls.verify(orderDao).lockById(1);
        calls.verify(appointmentService).lockById(42);
    }

    @Test
    void settlementForCancelledAppointmentRequestsRefundWithoutConfirmingOrQueueing() throws Exception {
        stubValidNotification("75000.00", "valid");
        when(midtrans.getTransactionStatus(GATEWAY_ORDER_ID)).thenReturn(statusResponse(
                GATEWAY_ORDER_ID, "200", "75000.00", "settlement"));
        when(orderDao.lockById(1)).thenReturn(Optional.of(order(CommerceOrderStatus.CANCELLED)));
        when(appointmentService.lockById(42)).thenReturn(Optional.of(Appointment.builder().id(42)
                .patientId(2).status(AppointmentStatus.CANCELLED).build()));

        paymentOrderService.handleNotification(notification("75000.00", "valid"));

        verify(orderDao).updateOrderStatus(1, CommerceOrderStatus.PAID.name(), true);
        verify(appointmentChangeService).requestRefundForLatePayment(
                org.mockito.ArgumentMatchers.argThat(order -> order.getStatus() == CommerceOrderStatus.CANCELLED),
                org.mockito.ArgumentMatchers.argThat(appointment -> appointment.getStatus() == AppointmentStatus.CANCELLED));
        verify(appointmentService, never()).confirm(42);
        verify(queueService, never()).createQueueEntry(org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void duplicateSettlementNotificationIsIdempotent() throws Exception {
        stubValidNotification("75000.00", "valid");
        when(midtrans.getTransactionStatus(GATEWAY_ORDER_ID)).thenReturn(statusResponse(
                GATEWAY_ORDER_ID, "200", "75000.00", "settlement"));
        when(orderDao.lockById(1)).thenReturn(
                Optional.of(order(CommerceOrderStatus.UNPAID)),
                Optional.of(order(CommerceOrderStatus.PAID)));
        when(appointmentService.lockById(42)).thenReturn(Optional.of(Appointment.builder().id(42)
                .status(AppointmentStatus.APPROVED_AWAITING_PAYMENT).build()));

        paymentOrderService.handleNotification(notification("75000.00", "valid"));
        paymentOrderService.handleNotification(notification("75000.00", "valid"));

        verify(orderDao, times(1)).updateAttemptStatus(8, PaymentAttemptStatus.PAID, "tx-123", "credit_card", AMOUNT, true);
        verify(orderDao, times(1)).updateOrderStatus(1, CommerceOrderStatus.PAID.name(), true);
        verify(appointmentService, times(1)).confirm(42);
    }

    private void stubValidNotification(String grossAmount, String signature) {
        when(midtrans.verifySignature(GATEWAY_ORDER_ID, "200", grossAmount, signature)).thenReturn(true);
        when(orderDao.findByGatewayOrderId(GATEWAY_ORDER_ID)).thenReturn(Optional.of(order(CommerceOrderStatus.UNPAID)));
        when(orderDao.findAttemptByGatewayOrderId(GATEWAY_ORDER_ID))
                .thenReturn(Optional.of(attempt(PaymentAttemptStatus.CREATED)));
    }

    private PaymentOrderService.MidtransNotification notification(String grossAmount, String signature) {
        return new PaymentOrderService.MidtransNotification(GATEWAY_ORDER_ID, "200", grossAmount,
                signature, "settlement", "tx-123", "credit_card", "accept");
    }

    private PaymentOrder order(CommerceOrderStatus status) {
        return PaymentOrder.builder().id(1).orderCode("ORDER-1").patientId(2)
                .orderType(CommerceOrderType.APPOINTMENT).referenceId(42)
                .totalAmount(AMOUNT).status(status).build();
    }

    private PaymentAttempt attempt(PaymentAttemptStatus status) {
        return PaymentAttempt.builder().id(8).orderId(1).gatewayOrderId(GATEWAY_ORDER_ID).status(status).build();
    }

    private Appointment awaitingPaymentAppointment() {
        return Appointment.builder().id(42).status(AppointmentStatus.APPROVED_AWAITING_PAYMENT).build();
    }

    private JsonNode statusResponse(String orderId, String statusCode, String grossAmount, String transactionStatus)
            throws Exception {
        return objectMapper.readTree("""
                {
                  "order_id": "%s",
                  "status_code": "%s",
                  "gross_amount": "%s",
                  "transaction_status": "%s",
                  "transaction_id": "tx-123",
                  "payment_type": "credit_card",
                  "fraud_status": "accept"
                }
                """.formatted(orderId, statusCode, grossAmount, transactionStatus));
    }
}
