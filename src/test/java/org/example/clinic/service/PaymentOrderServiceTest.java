package org.example.clinic.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.clinic.dao.AppointmentSlotDao;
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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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

    @InjectMocks
    private PaymentOrderService paymentOrderService;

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

    @Test
    void rejectsVerifiedStatusCodeMismatch() throws Exception {
        stubValidNotification("75000.00", "valid");
        when(midtrans.getTransactionStatus(GATEWAY_ORDER_ID))
                .thenReturn(statusResponse(GATEWAY_ORDER_ID, "500", "75000.00", "settlement"));

        assertThatThrownBy(() -> paymentOrderService.handleNotification(notification("75000.00", "valid")))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("status does not match");

        verify(orderDao, never()).lockById(1);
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
        when(appointmentService.findById(42)).thenReturn(Optional.of(Appointment.builder().id(42)
                .status(AppointmentStatus.APPROVED_AWAITING_PAYMENT).build()));

        paymentOrderService.handleNotification(notification("75000.00", "valid"));

        verify(orderDao).updateAttemptStatus(8, PaymentAttemptStatus.PAID, "tx-123", "credit_card", AMOUNT, true);
        verify(orderDao).updateOrderStatus(1, CommerceOrderStatus.PAID.name(), true);
        verify(appointmentService).confirm(42);
    }

    @Test
    void duplicateSettlementNotificationIsIdempotent() throws Exception {
        stubValidNotification("75000.00", "valid");
        when(midtrans.getTransactionStatus(GATEWAY_ORDER_ID)).thenReturn(statusResponse(
                GATEWAY_ORDER_ID, "200", "75000.00", "settlement"));
        when(orderDao.lockById(1)).thenReturn(
                Optional.of(order(CommerceOrderStatus.UNPAID)),
                Optional.of(order(CommerceOrderStatus.PAID)));
        when(appointmentService.findById(42)).thenReturn(Optional.of(Appointment.builder().id(42)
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
