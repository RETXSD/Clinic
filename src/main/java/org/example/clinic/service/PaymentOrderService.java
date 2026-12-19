package org.example.clinic.service;

import com.fasterxml.jackson.databind.JsonNode;
import org.example.clinic.config.PaymentExpirySettings;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.scheduling.annotation.Scheduled;
import org.example.clinic.dao.*;
import org.example.clinic.entity.*;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
public class PaymentOrderService {
    private static final Logger logger = LoggerFactory.getLogger(PaymentOrderService.class);
    // Midtrans transaction status codes: https://docs.midtrans.com/reference/code-statuses.
    private static final Set<String> ACCEPTED_VERIFIED_STATUS_CODES = Set.of("200", "201", "202", "407");

    private final PaymentOrderDao orderDao;
    private final AppointmentService appointmentService;
    private final AppointmentChangeService appointmentChangeService;
    private final MedicalRecordDao medicalRecordDao;
    private final PrescriptionDao prescriptionDao;
    private final PrescriptionItemDao prescriptionItemDao;
    private final MedicineDao medicineDao;
    private final UserService userService;
    private final QueueService queueService;
    private final MidtransGateway midtrans;
    private final PaymentExpirySettings expirySettings;

    public PaymentOrderService(PaymentOrderDao orderDao,
                               AppointmentService appointmentService,
                               AppointmentChangeService appointmentChangeService,
                               MedicalRecordDao medicalRecordDao,
                               PrescriptionDao prescriptionDao,
                               PrescriptionItemDao prescriptionItemDao,
                               MedicineDao medicineDao,
                               UserService userService,
                               QueueService queueService,
                               MidtransGateway midtrans,
                               PaymentExpirySettings expirySettings) {
        this.orderDao = orderDao;
        this.appointmentService = appointmentService;
        this.appointmentChangeService = appointmentChangeService;
        this.medicalRecordDao = medicalRecordDao;
        this.prescriptionDao = prescriptionDao;
        this.prescriptionItemDao = prescriptionItemDao;
        this.medicineDao = medicineDao;
        this.userService = userService;
        this.queueService = queueService;
        this.midtrans = midtrans;
        this.expirySettings = expirySettings;
    }

    public boolean isConfigured() { return midtrans.isConfigured(); }

    @Scheduled(fixedDelayString = "${clinic.payments.reservation-cleanup-ms:900000}",
            initialDelayString = "${clinic.payments.cleanup-initial-delay-ms:60000}")
    @Transactional
    public void cleanupExpiredUnpaidOrders() {
        int expiryMinutes = expirySettings.minutes();
        for (Integer candidateId : orderDao.findUnpaidOrderIdsOlderThan(expiryMinutes)) {
            PaymentOrder order = orderDao.lockById(candidateId).orElse(null);
            if (order == null || order.getStatus() != CommerceOrderStatus.UNPAID
                    || !orderDao.isOrderOlderThan(order.getId(), expiryMinutes)
                    ) continue;

            PaymentAttempt latestAttempt = orderDao.findLatestAttempt(order.getId()).orElse(null);
            if (order.getOrderType() == CommerceOrderType.APPOINTMENT) {
                if (latestAttempt == null) {
                    cancelUnpaidAppointmentOrder(order);
                    continue;
                }
                if (latestAttempt.getStatus() == PaymentAttemptStatus.PAID) continue;
                if (latestAttempt.getStatus() == PaymentAttemptStatus.EXPIRED
                        || latestAttempt.getStatus() == PaymentAttemptStatus.CANCELLED) {
                    cancelUnpaidAppointmentOrder(order);
                    continue;
                }
                if (latestAttempt.getCreatedAt() != null
                        && !orderDao.isLatestAttemptOlderThan(order.getId(), expiryMinutes)) continue;
                if (latestAttempt.getStatus() == PaymentAttemptStatus.PENDING) {
                    if (!midtrans.isConfigured()) continue;
                    try {
                        JsonNode verified = midtrans.getTransactionStatus(latestAttempt.getGatewayOrderId());
                        applyStatusFromServer(order, latestAttempt, verified);
                    } catch (MidtransGateway.MidtransException ex) {
                        // Retry on the next scheduled pass if the gateway is temporarily unavailable.
                        continue;
                    }
                    order = orderDao.lockById(order.getId()).orElse(null);
                    if (order == null || order.getStatus() != CommerceOrderStatus.UNPAID) continue;
                    latestAttempt = orderDao.findLatestAttempt(order.getId()).orElse(null);
                    if (latestAttempt == null || latestAttempt.getStatus() == PaymentAttemptStatus.PENDING
                            || latestAttempt.getStatus() == PaymentAttemptStatus.PAID) continue;
                }
                if (latestAttempt.getStatus() != PaymentAttemptStatus.PAID) cancelUnpaidAppointmentOrder(order);
            } else if (latestAttempt == null) {
                releaseReservation(order);
            }
        }
    }

    @Transactional
    public PaymentOrder createAppointmentOrder(Integer appointmentId) {
        Appointment appointment = appointmentService.findById(appointmentId)
                .orElseThrow(() -> new IllegalArgumentException("Appointment not found."));
        if (appointment.getStatus() != AppointmentStatus.APPROVED_AWAITING_PAYMENT) {
            throw new IllegalStateException("The appointment is not awaiting payment.");
        }
        if (appointment.getServicePriceSnapshot() == null || appointment.getServicePriceSnapshot().signum() <= 0) {
            throw new IllegalStateException("This appointment does not have a valid service price.");
        }
        var existing = orderDao.findByReference(CommerceOrderType.APPOINTMENT.name(), appointmentId);
        if (existing.isPresent()) return hydrate(existing.get());

        BigDecimal amount = rupiah(appointment.getServicePriceSnapshot());
        PaymentOrder order = orderDao.saveOrder(PaymentOrder.builder()
                .orderCode(newOrderCode())
                .patientId(appointment.getPatientId())
                .orderType(CommerceOrderType.APPOINTMENT)
                .referenceId(appointmentId)
                .description(appointment.getServiceNameSnapshot() == null ? "Clinic appointment" : appointment.getServiceNameSnapshot())
                .totalAmount(amount)
                .status(CommerceOrderStatus.UNPAID)
                .build());
        orderDao.saveItem(PaymentOrderItem.builder().orderId(order.getId()).itemName(order.getDescription())
                .quantity(1).unitPrice(amount).subtotal(amount).build());
        return hydrate(order);
    }

    @Transactional
    public PaymentOrder createPrescriptionOrder(Integer prescriptionId, Integer pharmacistId) {
        PaymentOrder order = orderDao.lockByReference(CommerceOrderType.PRESCRIPTION.name(), prescriptionId)
                .orElse(null);
        Prescription prescription = prescriptionDao.findById(prescriptionId)
                .orElseThrow(() -> new IllegalArgumentException("Prescription not found."));
        if (prescription.getStatus() != PrescriptionStatus.PENDING
                && prescription.getStatus() != PrescriptionStatus.READY_FOR_PAYMENT) {
            throw new IllegalStateException("This prescription is not waiting for a pharmacy order.");
        }
        if (order != null) {
            if (order.getStatus() == CommerceOrderStatus.PAID) throw new IllegalStateException("This prescription has already been paid.");
            ensureStockReserved(order);
            prescriptionDao.updateStatus(prescriptionId, PrescriptionStatus.READY_FOR_PAYMENT, pharmacistId);
            return hydrate(order);
        }

        MedicalRecord record = medicalRecordDao.findById(prescription.getMedicalRecordId())
                .orElseThrow(() -> new IllegalStateException("Prescription medical record is missing."));
        Appointment appointment = appointmentService.findById(record.getAppointmentId())
                .orElseThrow(() -> new IllegalStateException("Prescription appointment is missing."));
        List<PrescriptionItem> prescribedItems = prescriptionItemDao.findByPrescriptionId(prescriptionId);
        if (prescribedItems.isEmpty()) throw new IllegalStateException("Add at least one medicine to the prescription.");

        List<PaymentOrderItem> items = prescribedItems.stream().map(item -> {
            Medicine medicine = medicineDao.findById(item.getMedicineId())
                    .orElseThrow(() -> new IllegalStateException("A prescribed medicine is no longer available."));
            if (item.getQuantity() == null || item.getQuantity() < 1) throw new IllegalStateException("Prescription quantity must be at least one.");
            BigDecimal unit = rupiah(medicine.getPrice());
            return PaymentOrderItem.builder().medicineId(medicine.getId()).itemName(medicine.getName())
                    .quantity(item.getQuantity()).unitPrice(unit)
                    .subtotal(unit.multiply(BigDecimal.valueOf(item.getQuantity()))).stockReserved(true).build();
        }).toList();
        BigDecimal total = items.stream().map(PaymentOrderItem::getSubtotal).reduce(BigDecimal.ZERO, BigDecimal::add);

        for (PaymentOrderItem item : items) {
            if (!medicineDao.reserveStock(item.getMedicineId(), item.getQuantity())) {
                throw new IllegalStateException("Insufficient stock for " + item.getItemName() + ".");
            }
        }

        order = orderDao.saveOrder(PaymentOrder.builder().orderCode(newOrderCode()).patientId(appointment.getPatientId())
                .orderType(CommerceOrderType.PRESCRIPTION).referenceId(prescriptionId)
                .description("Prescription #" + prescriptionId).totalAmount(total).status(CommerceOrderStatus.UNPAID).build());
        for (PaymentOrderItem item : items) {
            item.setOrderId(order.getId());
            orderDao.saveItem(item);
        }
        prescriptionDao.updateStatus(prescriptionId, PrescriptionStatus.READY_FOR_PAYMENT, pharmacistId);
        return hydrate(order);
    }

    // Persist the failed attempt and release reserved medicine stock even though
    // the gateway error is rethrown to the controller.
    @Transactional(noRollbackFor = MidtransGateway.MidtransException.class)
    public String checkoutUrl(Integer orderId, Integer patientId) {
        if (!midtrans.isConfigured()) throw new MidtransGateway.MidtransNotConfiguredException();
        PaymentOrder order = orderDao.lockById(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!order.getPatientId().equals(patientId)) throw new SecurityException("Payment order does not belong to this patient.");
        if (order.getStatus() != CommerceOrderStatus.UNPAID) throw new IllegalStateException("This order is not payable.");
        if (order.getOrderType() == CommerceOrderType.APPOINTMENT) {
            Appointment appointment = appointmentService.findById(order.getReferenceId()).orElseThrow();
            if (appointment.getStatus() != AppointmentStatus.APPROVED_AWAITING_PAYMENT) {
                throw new IllegalStateException("This appointment is not awaiting payment.");
            }
        }

        PaymentAttempt attempt = orderDao.findLatestAttempt(orderId).orElse(null);
        if (attempt != null && attempt.getStatus() == PaymentAttemptStatus.PENDING) {
            JsonNode status = midtrans.getTransactionStatus(attempt.getGatewayOrderId());
            applyStatusFromServer(order, attempt, status);
            order = orderDao.lockById(orderId).orElseThrow();
            if (order.getStatus() == CommerceOrderStatus.PAID) throw new IllegalStateException("This order has already been paid.");
            if (order.getStatus() != CommerceOrderStatus.UNPAID) throw new IllegalStateException("This order is no longer payable.");
            attempt = orderDao.findLatestAttempt(orderId).orElseThrow();
            if (attempt.getStatus() == PaymentAttemptStatus.PENDING && attempt.getRedirectUrl() != null) return attempt.getRedirectUrl();
        }

        if (order.getOrderType() == CommerceOrderType.PRESCRIPTION) {
            ensureStockReserved(order);
            prescriptionDao.updateStatus(order.getReferenceId(), PrescriptionStatus.READY_FOR_PAYMENT, null);
        }

        String gatewayOrderId = "CL-" + UUID.randomUUID().toString().replace("-", "");
        attempt = orderDao.saveAttempt(PaymentAttempt.builder().orderId(orderId).gatewayOrderId(gatewayOrderId)
                .status(PaymentAttemptStatus.CREATED).build());
        List<PaymentOrderItem> items = orderDao.findItems(orderId);
        var patient = userService.findById(patientId).orElse(null);
        try {
            var snap = midtrans.createSnap(order, new MidtransGateway.PaymentAttemptContext(gatewayOrderId),
                    items, patient == null ? null : patient.getName(), patient == null ? null : patient.getEmail());
            attempt.setSnapToken(snap.token());
            attempt.setRedirectUrl(snap.redirectUrl());
            orderDao.updateAttemptCheckout(attempt);
            return snap.redirectUrl();
        } catch (RuntimeException ex) {
            orderDao.updateAttemptStatus(attempt.getId(), PaymentAttemptStatus.FAILED, null, null, null, false);
            releaseReservation(order);
            throw ex;
        }
    }

    @Transactional
    public NotificationResult handleNotification(MidtransNotification notification) {
        if (notification == null || notification.orderId() == null || notification.statusCode() == null
                || notification.grossAmount() == null || notification.signatureKey() == null) {
            throw new NotificationSecurityException(NotificationRejectionReason.MALFORMED,
                    NotificationAuditOutcome.ERROR, false, "Invalid Midtrans notification signature.");
        }
        if (!midtrans.verifySignature(notification.orderId(), notification.statusCode(),
                notification.grossAmount(), notification.signatureKey())) {
            throw new NotificationSecurityException(NotificationRejectionReason.INVALID_SIGNATURE,
                    NotificationAuditOutcome.REJECTED_SIGNATURE, false,
                    "Invalid Midtrans notification signature.");
        }
        PaymentOrder order = orderDao.findByGatewayOrderId(notification.orderId())
                .orElseThrow(() -> new UnknownNotificationOrderException("Unknown Midtrans order."));
        PaymentAttempt attempt = orderDao.findAttemptByGatewayOrderId(notification.orderId())
                .orElseThrow(() -> new UnknownNotificationOrderException("Unknown payment attempt."));
        BigDecimal notificationAmount;
        try {
            notificationAmount = new BigDecimal(notification.grossAmount());
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Malformed Midtrans notification amount.", exception);
        }
        if (notificationAmount.compareTo(order.getTotalAmount()) != 0) {
            throw new NotificationSecurityException(NotificationRejectionReason.AMOUNT_MISMATCH,
                    NotificationAuditOutcome.REJECTED_AMOUNT, true,
                    "Midtrans amount does not match the order.");
        }

        JsonNode verified = midtrans.getTransactionStatus(notification.orderId());
        try {
            validateVerifiedStatusResponse(verified, notification.orderId(), order.getTotalAmount(),
                    "Midtrans status does not match the payment order.");
        } catch (SecurityException | NumberFormatException | NullPointerException exception) {
            throw new NotificationSecurityException(verifiedRejectionReason(verified, notification.orderId(),
                    order.getTotalAmount()), NotificationAuditOutcome.REJECTED_VERIFICATION, true,
                    exception.getMessage());
        }
        String status = verified.path("transaction_status").asText("").toLowerCase(Locale.ROOT);
        String fraudStatus = verified.path("fraud_status").asText("");
        String grossAmount = verified.path("gross_amount").asText("");

        PaymentAttemptStatus attemptStatus = switch (status) {
            case "settlement" -> PaymentAttemptStatus.PAID;
            case "capture" -> fraudStatus.isBlank() || "accept".equalsIgnoreCase(fraudStatus)
                    ? PaymentAttemptStatus.PAID : PaymentAttemptStatus.PENDING;
            case "expire" -> PaymentAttemptStatus.EXPIRED;
            case "cancel" -> PaymentAttemptStatus.CANCELLED;
            case "deny", "failure" -> PaymentAttemptStatus.FAILED;
            default -> PaymentAttemptStatus.PENDING;
        };

        PaymentOrder locked = orderDao.lockById(order.getId()).orElseThrow();
        PaymentAttempt currentAttempt = orderDao.findAttemptByGatewayOrderId(notification.orderId()).orElseThrow();
        if (locked.getStatus() == CommerceOrderStatus.PAID || currentAttempt.getStatus() == PaymentAttemptStatus.PAID) {
            return new NotificationResult(NotificationDisposition.DUPLICATE, status, locked.getStatus());
        }

        boolean paid = attemptStatus == PaymentAttemptStatus.PAID;
        orderDao.updateAttemptStatus(currentAttempt.getId(), attemptStatus,
                verified.path("transaction_id").asText(null), verified.path("payment_type").asText(null),
                new BigDecimal(grossAmount), paid);
        if (paid) {
            orderDao.updateOrderStatus(locked.getId(), CommerceOrderStatus.PAID.name(), true);
            fulfill(locked);
        } else if (attemptStatus == PaymentAttemptStatus.EXPIRED
                || attemptStatus == PaymentAttemptStatus.CANCELLED
                || attemptStatus == PaymentAttemptStatus.FAILED) {
            PaymentAttempt latest = orderDao.findLatestAttempt(locked.getId()).orElse(null);
            if (latest != null && latest.getId().equals(currentAttempt.getId())) {
                handleTerminalAttempt(locked);
            }
        }
        CommerceOrderStatus resultingStatus = paid ? CommerceOrderStatus.PAID
                : orderDao.findById(locked.getId()).map(PaymentOrder::getStatus).orElse(locked.getStatus());
        return new NotificationResult(NotificationDisposition.ACCEPTED, status, resultingStatus);
    }

    private NotificationRejectionReason verifiedRejectionReason(JsonNode verified, String expectedOrderId,
                                                                 BigDecimal expectedAmount) {
        if (verified == null || !verified.isObject()) return NotificationRejectionReason.MALFORMED;
        if (!expectedOrderId.equals(verified.path("order_id").asText())) {
            return NotificationRejectionReason.ORDER_ID_MISMATCH;
        }
        String statusCode = verified.path("status_code").asText("");
        if (!ACCEPTED_VERIFIED_STATUS_CODES.contains(statusCode)) return NotificationRejectionReason.BAD_STATUS_CODE;
        String grossAmount = verified.path("gross_amount").asText("");
        if (grossAmount.isBlank()) return NotificationRejectionReason.AMOUNT_MISMATCH;
        try {
            if (new BigDecimal(grossAmount).compareTo(expectedAmount) != 0) {
                return NotificationRejectionReason.AMOUNT_MISMATCH;
            }
        } catch (NumberFormatException ignored) {
            return NotificationRejectionReason.MALFORMED;
        }
        return NotificationRejectionReason.MALFORMED;
    }

    @Transactional
    public void refreshStatus(Integer orderId, Integer patientId) {
        PaymentOrder order = orderDao.lockById(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!order.getPatientId().equals(patientId)) throw new SecurityException("Payment order does not belong to this patient.");
        PaymentAttempt attempt = orderDao.findLatestAttempt(orderId).orElseThrow(() -> new IllegalStateException("No payment attempt exists."));
        if (attempt.getStatus() == PaymentAttemptStatus.PAID) return;
        JsonNode status = midtrans.getTransactionStatus(attempt.getGatewayOrderId());
        applyStatusFromServer(order, attempt, status);
    }

    public List<PaymentOrder> findPatientOrders(Integer patientId) {
        return orderDao.findByPatientId(patientId).stream().map(this::hydrate).toList();
    }

    @Transactional
    public void completePrescriptionWithCash(Integer prescriptionId, Integer receptionistId) {
        // Share the order lock used by online checkout and settlement before checking the current state.
        PaymentOrder order = orderDao.lockByReference(CommerceOrderType.PRESCRIPTION.name(), prescriptionId)
                .orElse(null);
        Prescription prescription = prescriptionDao.findById(prescriptionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (order == null) {
            throw new IllegalStateException("Create an invoice before recording cash payment.");
        }
        if (order.getStatus() == CommerceOrderStatus.PAID) {
            throw new IllegalStateException("This prescription has already been paid.");
        }
        if (order.getStatus() != CommerceOrderStatus.UNPAID
                || prescription.getStatus() != PrescriptionStatus.READY_FOR_PAYMENT) {
            throw new IllegalStateException("This prescription is not ready for cash payment.");
        }
        if (orderDao.hasUnresolvedPaymentAttempt(order.getId())) {
            throw new IllegalStateException("An online payment is still active. Check its status before accepting cash.");
        }

        ensureStockReserved(order);
        consumeReservedMedicineItems(order.getId());
        PaymentAttempt cash = orderDao.saveAttempt(PaymentAttempt.builder()
                .orderId(order.getId()).gatewayOrderId("CASH-" + order.getId())
                .status(PaymentAttemptStatus.PAID).build());
        orderDao.updateAttemptStatus(cash.getId(), PaymentAttemptStatus.PAID, null, "cash", order.getTotalAmount(), true);
        orderDao.updateOrderStatus(order.getId(), CommerceOrderStatus.PAID.name(), true);
        prescriptionDao.updateStatus(prescriptionId, PrescriptionStatus.DISPENSED, receptionistId);
    }

    @Transactional
    public void markPrescriptionHandedOver(Integer prescriptionId, Integer pharmacistId) {
        PaymentOrder order = orderDao.findByReference(CommerceOrderType.PRESCRIPTION.name(), prescriptionId)
                .orElseThrow(() -> new IllegalStateException("The prescription invoice has not been created."));
        if (order.getStatus() != CommerceOrderStatus.PAID) {
            throw new IllegalStateException("Medicine can only be handed over after payment has been verified.");
        }
        Prescription prescription = prescriptionDao.findById(prescriptionId)
                .orElseThrow(() -> new IllegalArgumentException("Prescription not found."));
        if (prescription.getStatus() == PrescriptionStatus.DISPENSED) return;
        if (prescription.getStatus() != PrescriptionStatus.READY_FOR_PICKUP) {
            throw new IllegalStateException("The prescription is not ready for pickup.");
        }
        prescriptionDao.updateStatus(prescriptionId, PrescriptionStatus.DISPENSED, pharmacistId);
    }

    public List<PaymentOrder> findAllOrders() {
        return orderDao.findAll().stream().map(this::hydrate).toList();
    }

    public PaymentOrder findOrder(Integer orderId) {
        return orderDao.findById(orderId).map(this::hydrate).orElseThrow(() -> new IllegalArgumentException("Payment order not found."));
    }

    public java.util.Optional<PaymentOrder> findOrderIfPresent(Integer orderId) {
        return orderDao.findById(orderId).map(this::hydrate);
    }

    public java.util.Optional<PaymentOrder> findPrescriptionOrder(Integer prescriptionId) {
        return orderDao.findByReference(CommerceOrderType.PRESCRIPTION.name(), prescriptionId).map(this::hydrate);
    }

    public java.util.Optional<PaymentOrder> findAppointmentOrder(Integer appointmentId) {
        return orderDao.findByReference(CommerceOrderType.APPOINTMENT.name(), appointmentId).map(this::hydrate);
    }

    private void applyStatusFromServer(PaymentOrder order, PaymentAttempt attempt, JsonNode verified) {
        validateVerifiedStatusResponse(verified, attempt.getGatewayOrderId(), order.getTotalAmount(),
                "Midtrans status response does not match the payment attempt.");
        String status = verified.path("transaction_status").asText("").toLowerCase(Locale.ROOT);
        String fraud = verified.path("fraud_status").asText("");
        PaymentAttemptStatus attemptStatus = switch (status) {
            case "settlement" -> PaymentAttemptStatus.PAID;
            case "capture" -> fraud.isBlank() || "accept".equalsIgnoreCase(fraud) ? PaymentAttemptStatus.PAID : PaymentAttemptStatus.PENDING;
            case "expire" -> PaymentAttemptStatus.EXPIRED;
            case "cancel" -> PaymentAttemptStatus.CANCELLED;
            case "deny", "failure" -> PaymentAttemptStatus.FAILED;
            default -> PaymentAttemptStatus.PENDING;
        };
        PaymentOrder locked = orderDao.lockById(order.getId()).orElseThrow();
        if (locked.getStatus() == CommerceOrderStatus.PAID || attempt.getStatus() == PaymentAttemptStatus.PAID) return;
        BigDecimal amount = new BigDecimal(verified.path("gross_amount").asText("0"));
        if (amount.compareTo(locked.getTotalAmount()) != 0) throw new SecurityException("Midtrans amount does not match the order.");
        boolean paid = attemptStatus == PaymentAttemptStatus.PAID;
        orderDao.updateAttemptStatus(attempt.getId(), attemptStatus,
                verified.path("transaction_id").asText(null), verified.path("payment_type").asText(null), amount, paid);
        if (paid) {
            orderDao.updateOrderStatus(locked.getId(), CommerceOrderStatus.PAID.name(), true);
            fulfill(locked);
        } else if (attemptStatus == PaymentAttemptStatus.EXPIRED || attemptStatus == PaymentAttemptStatus.CANCELLED
                || attemptStatus == PaymentAttemptStatus.FAILED) {
            PaymentAttempt latest = orderDao.findLatestAttempt(locked.getId()).orElse(null);
            if (latest != null && latest.getId().equals(attempt.getId())) {
                handleTerminalAttempt(locked);
            }
        }
    }

    private void validateVerifiedStatusResponse(JsonNode verified, String expectedGatewayOrderId,
                                                BigDecimal expectedAmount, String mismatchMessage) {
        String statusCode = verified.path("status_code").asText("");
        String grossAmount = verified.path("gross_amount").asText("");
        if (!expectedGatewayOrderId.equals(verified.path("order_id").asText())
                || !ACCEPTED_VERIFIED_STATUS_CODES.contains(statusCode)
                || grossAmount.isBlank()
                || new BigDecimal(grossAmount).compareTo(expectedAmount) != 0) {
            throw new SecurityException(mismatchMessage);
        }
    }

    private void handleTerminalAttempt(PaymentOrder order) {
        if (order.getOrderType() == CommerceOrderType.APPOINTMENT) {
            cancelUnpaidAppointmentOrder(order);
        } else {
            releaseReservation(order);
        }
    }

    private void cancelUnpaidAppointmentOrder(PaymentOrder order) {
        Appointment appointment = appointmentService.findById(order.getReferenceId()).orElse(null);
        if (appointment != null && appointment.getStatus() == AppointmentStatus.APPROVED_AWAITING_PAYMENT) {
            appointmentChangeService.cancel(appointment.getId(),
                    new Actor(Actor.Role.SYSTEM, null), "Payment expired or failed");
        } else {
            orderDao.updateOrderStatus(order.getId(), CommerceOrderStatus.CANCELLED.name(), false);
        }
    }

    private void fulfill(PaymentOrder order) {
        if (order.getOrderType() == CommerceOrderType.APPOINTMENT) {
            Appointment appointment = appointmentService.lockById(order.getReferenceId()).orElseThrow();
            if (order.getStatus() == CommerceOrderStatus.CANCELLED
                    || appointment.getStatus() == AppointmentStatus.CANCELLED) {
                appointmentChangeService.requestRefundForLatePayment(order, appointment);
                logger.info("Payment settled after cancellation; orderId={}", order.getId());
                return;
            }
            if (appointment.getStatus() == AppointmentStatus.APPROVED_AWAITING_PAYMENT) {
                appointmentService.confirm(appointment.getId());
                if (appointment.getDoctorId() != null) {
                    queueService.findByAppointmentId(appointment.getId()).orElseGet(() ->
                            queueService.createQueueEntry(appointment.getId(), appointment.getDoctorId(), appointment.getDate()));
                }
            }
            return;
        }

        consumeReservedMedicineItems(order.getId());
        prescriptionDao.updateStatus(order.getReferenceId(), PrescriptionStatus.READY_FOR_PICKUP, null);
    }

    private void consumeReservedMedicineItems(Integer orderId) {
        for (PaymentOrderItem item : orderDao.findReservedMedicineItems(orderId)) {
            medicineDao.consumeReservedStock(item.getMedicineId(), item.getQuantity());
            orderDao.markItemStockReserved(item.getId(), false);
        }
    }

    private void ensureStockReserved(PaymentOrder order) {
        List<PaymentOrderItem> items = orderDao.findItems(order.getId());
        for (PaymentOrderItem item : items) {
            if (item.getMedicineId() != null && !item.isStockReserved()) {
                if (!medicineDao.reserveStock(item.getMedicineId(), item.getQuantity())) {
                    throw new IllegalStateException("Insufficient stock for " + item.getItemName() + ".");
                }
                orderDao.markItemStockReserved(item.getId(), true);
            }
        }
    }

    private void releaseReservation(PaymentOrder order) {
        for (PaymentOrderItem item : orderDao.findReservedMedicineItems(order.getId())) {
            medicineDao.releaseReservedStock(item.getMedicineId(), item.getQuantity());
            orderDao.markItemStockReserved(item.getId(), false);
        }
        if (order.getOrderType() == CommerceOrderType.PRESCRIPTION) {
            prescriptionDao.updateStatus(order.getReferenceId(), PrescriptionStatus.PENDING, null);
        }
    }

    private PaymentOrder hydrate(PaymentOrder order) {
        order.setItems(orderDao.findItems(order.getId()));
        order.setLatestAttempt(orderDao.findLatestAttempt(order.getId()).orElse(null));
        return order;
    }

    private BigDecimal rupiah(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) throw new IllegalArgumentException("Price must be greater than zero.");
        return amount.setScale(0, RoundingMode.HALF_UP);
    }

    private String newOrderCode() {
        return "ORD-" + UUID.randomUUID().toString().replace("-", "").substring(0, 32).toUpperCase(Locale.ROOT);
    }

    public enum NotificationDisposition { ACCEPTED, DUPLICATE }

    public enum NotificationRejectionReason {
        INVALID_SIGNATURE, UNKNOWN_ORDER, AMOUNT_MISMATCH, ORDER_ID_MISMATCH, BAD_STATUS_CODE, MALFORMED
    }

    public enum NotificationAuditOutcome {
        ACCEPTED, DUPLICATE, REJECTED_SIGNATURE, REJECTED_UNKNOWN_ORDER, REJECTED_AMOUNT,
        REJECTED_VERIFICATION, ERROR
    }

    public interface NotificationRejection {
        NotificationRejectionReason reason();
        NotificationAuditOutcome auditOutcome();
        boolean signatureValid();
    }

    public record NotificationResult(NotificationDisposition disposition, String transactionStatus,
                                     CommerceOrderStatus orderStatus) {}

    public static class NotificationSecurityException extends SecurityException implements NotificationRejection {
        private final NotificationRejectionReason reason;
        private final NotificationAuditOutcome auditOutcome;
        private final boolean signatureValid;

        public NotificationSecurityException(NotificationRejectionReason reason, NotificationAuditOutcome auditOutcome,
                                             boolean signatureValid, String message) {
            super(message);
            this.reason = reason;
            this.auditOutcome = auditOutcome;
            this.signatureValid = signatureValid;
        }

        @Override public NotificationRejectionReason reason() { return reason; }
        @Override public NotificationAuditOutcome auditOutcome() { return auditOutcome; }
        @Override public boolean signatureValid() { return signatureValid; }
    }

    public static class UnknownNotificationOrderException extends IllegalArgumentException
            implements NotificationRejection {
        public UnknownNotificationOrderException(String message) { super(message); }
        @Override public NotificationRejectionReason reason() { return NotificationRejectionReason.UNKNOWN_ORDER; }
        @Override public NotificationAuditOutcome auditOutcome() { return NotificationAuditOutcome.REJECTED_UNKNOWN_ORDER; }
        @Override public boolean signatureValid() { return true; }
    }

    public record MidtransNotification(
            @com.fasterxml.jackson.annotation.JsonProperty("order_id") String orderId,
            @com.fasterxml.jackson.annotation.JsonProperty("status_code") String statusCode,
            @com.fasterxml.jackson.annotation.JsonProperty("gross_amount") String grossAmount,
            @com.fasterxml.jackson.annotation.JsonProperty("signature_key") String signatureKey,
            @com.fasterxml.jackson.annotation.JsonProperty("transaction_status") String transactionStatus,
            @com.fasterxml.jackson.annotation.JsonProperty("transaction_id") String transactionId,
            @com.fasterxml.jackson.annotation.JsonProperty("payment_type") String paymentType,
            @com.fasterxml.jackson.annotation.JsonProperty("fraud_status") String fraudStatus) {}
}
