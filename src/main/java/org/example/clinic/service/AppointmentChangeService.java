package org.example.clinic.service;

import org.example.clinic.config.AppointmentCancellationSettings;
import org.example.clinic.config.AppointmentRescheduleSettings;
import org.example.clinic.config.ClinicTime;
import org.example.clinic.dao.AppointmentEventDao;
import org.example.clinic.dao.NotificationDao;
import org.example.clinic.dao.PaymentOrderDao;
import org.example.clinic.dao.QueueDao;
import org.example.clinic.entity.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;

@Service
public class AppointmentChangeService {
    private static final Logger logger = LoggerFactory.getLogger(AppointmentChangeService.class);
    private static final String CANCELLED = "CANCELLED";
    private static final String REFUND_REQUESTED = "REFUND_REQUESTED";
    private static final String REFUNDED = "REFUNDED";
    private static final String REFUND_NOTICE = "A refund request was created. The clinic will contact you.";
    private static final String RESCHEDULED = "RESCHEDULED";

    private final PaymentOrderDao paymentOrderDao;
    private final AppointmentService appointmentService;
    private final QueueDao queueDao;
    private final QueueService queueService;
    private final SlotReservationService slotReservationService;
    private final AppointmentEventDao eventDao;
    private final NotificationDao notificationDao;
    private final ClinicTime clinicTime;
    private final AppointmentCancellationSettings cancellationSettings;
    private final AppointmentRescheduleSettings rescheduleSettings;

    public AppointmentChangeService(PaymentOrderDao paymentOrderDao,
                                    AppointmentService appointmentService,
                                    QueueDao queueDao,
                                    QueueService queueService,
                                    SlotReservationService slotReservationService,
                                    AppointmentEventDao eventDao,
                                    NotificationDao notificationDao,
                                    ClinicTime clinicTime,
                                    AppointmentCancellationSettings cancellationSettings,
                                    AppointmentRescheduleSettings rescheduleSettings) {
        this.paymentOrderDao = paymentOrderDao;
        this.appointmentService = appointmentService;
        this.queueDao = queueDao;
        this.queueService = queueService;
        this.slotReservationService = slotReservationService;
        this.eventDao = eventDao;
        this.notificationDao = notificationDao;
        this.clinicTime = clinicTime;
        this.cancellationSettings = cancellationSettings;
        this.rescheduleSettings = rescheduleSettings;
    }

    public int cancellationCutoffHours() {
        return cancellationSettings.cutoffHours();
    }

    public int rescheduleCutoffHours() {
        return rescheduleSettings.cutoffHours();
    }

    public int maxPatientRescheduleChanges() {
        return rescheduleSettings.maxPatientChanges();
    }

    @Transactional
    public void cancel(Integer appointmentId, Actor actor, String reason) {
        var orderReference = paymentOrderDao.findByReference(CommerceOrderType.APPOINTMENT.name(), appointmentId);
        PaymentOrder order = orderReference.flatMap(found -> paymentOrderDao.lockById(found.getId())).orElse(null);
        Appointment appointment = appointmentService.lockById(appointmentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        cancelLocked(appointment, order, actor, reason);
    }

    /** Rechecks the pending-reschedule status after taking the same order-then-appointment locks as cancellation. */
    @Transactional
    public boolean cancelUnansweredReschedule(Integer appointmentId, LocalDateTime requestedBefore) {
        var orderReference = paymentOrderDao.findByReference(CommerceOrderType.APPOINTMENT.name(), appointmentId);
        PaymentOrder order = orderReference.flatMap(found -> paymentOrderDao.lockById(found.getId())).orElse(null);
        Appointment appointment = appointmentService.lockById(appointmentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (appointment.getStatus() != AppointmentStatus.PENDING_RESCHEDULE
                || appointment.getRescheduleRequestedAt() == null
                || !appointment.getRescheduleRequestedAt().isBefore(requestedBefore)) {
            return false;
        }
        cancelLocked(appointment, order, new Actor(Actor.Role.SYSTEM, null),
                "No response to reschedule offers");
        return true;
    }

    private void cancelLocked(Appointment appointment, PaymentOrder order, Actor actor, String reason) {
        Integer appointmentId = appointment.getId();
        if (actor.role() == Actor.Role.PATIENT && !actor.userId().equals(appointment.getPatientId())) {
            throw new SecurityException("Appointment does not belong to this patient.");
        }
        if (appointment.getStatus() == AppointmentStatus.CANCELLED || appointment.getStatus() == AppointmentStatus.DONE) {
            throw new IllegalStateException("This appointment can no longer be cancelled.");
        }
        if (actor.role() == Actor.Role.PATIENT && appointment.getStatus() == AppointmentStatus.CONFIRMED) {
            LocalDateTime now = clinicTime.nowDateTime();
            LocalDateTime startsAt = appointment.getDate().atTime(appointment.getTime());
            if (startsAt.isBefore(now.plusHours(cancellationSettings.cutoffHours()))) {
                throw new IllegalStateException("Cancellation is closed within "
                        + cancellationSettings.cutoffHours() + " hours of the appointment. Contact the clinic.");
            }
        }

        String cleanReason = normalizeReason(reason);
        LocalDateTime now = clinicTime.nowDateTime();
        appointmentService.cancel(appointmentId, now, AppointmentCancelledBy.valueOf(actor.role().name()), cleanReason);
        queueDao.deleteByAppointmentId(appointmentId);

        if (order != null) {
            if (order.getStatus() == CommerceOrderStatus.UNPAID) {
                paymentOrderDao.updateOrderStatus(order.getId(), CommerceOrderStatus.CANCELLED.name(), false);
            } else if (order.getStatus() == CommerceOrderStatus.PAID) {
                requestRefund(order, appointment, actor.role(), actor.userId(), now,
                        cleanReason == null ? "Appointment cancelled after payment" : cleanReason);
            }
        }
        saveEvent(appointment, CANCELLED, actor.role(), actor.userId(), now,
                appointment.getDate(), appointment.getTime(), null, null, cleanReason);
    }

    // The order lookup happens before the schedule lock; READ_COMMITTED makes capacity checks see commits
    // from moves that completed while this transaction waited for that lock.
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void move(Integer appointmentId, Integer scheduleId, java.time.LocalDate date,
                     Actor actor, Kind kind) {
        var orderReference = paymentOrderDao.findByReference(CommerceOrderType.APPOINTMENT.name(), appointmentId);
        PaymentOrder order = orderReference.flatMap(found -> paymentOrderDao.lockById(found.getId())).orElse(null);

        Appointment appointment = appointmentService.lockById(appointmentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (actor.role() == Actor.Role.PATIENT && !actor.userId().equals(appointment.getPatientId())) {
            throw new SecurityException("Appointment does not belong to this patient.");
        }
        if (kind == Kind.VOLUNTARY && appointment.getStatus() != AppointmentStatus.CONFIRMED) {
            throw new IllegalStateException("Only confirmed appointments can be rescheduled.");
        }
        if (kind == Kind.FORCED && appointment.getStatus() != AppointmentStatus.CONFIRMED
                && appointment.getStatus() != AppointmentStatus.PENDING_RESCHEDULE
                && appointment.getStatus() != AppointmentStatus.APPROVED_AWAITING_PAYMENT) {
            throw new IllegalStateException("This appointment cannot be moved.");
        }
        if (actor.role() == Actor.Role.PATIENT && kind == Kind.FORCED
                && appointment.getStatus() != AppointmentStatus.PENDING_RESCHEDULE) {
            throw new IllegalStateException("This appointment cannot be moved.");
        }
        if (kind == Kind.VOLUNTARY) {
            if (appointment.getRescheduleCount() >= rescheduleSettings.maxPatientChanges()) {
                throw new IllegalStateException("No changes left.");
            }
            LocalDateTime now = clinicTime.nowDateTime();
            LocalDateTime startsAt = appointment.getDate().atTime(appointment.getTime());
            if (startsAt.isBefore(now.plusHours(rescheduleSettings.cutoffHours()))) {
                throw new IllegalStateException("Rescheduling is closed within "
                        + rescheduleSettings.cutoffHours() + " hours of the appointment.");
            }
        }
        if (appointment.getScheduleId() != null && appointment.getScheduleId().equals(scheduleId)
                && appointment.getDate().equals(date)) {
            throw new IllegalArgumentException("Please choose a different time slot.");
        }

        SlotReservationService.Reservation reservation = slotReservationService.reserve(
                appointment.getPatientId(), appointment.getSpecialization(), scheduleId, date,
                appointmentId, false);
        boolean paid = appointment.getStatus() == AppointmentStatus.CONFIRMED
                || (order != null && order.getStatus() == CommerceOrderStatus.PAID);
        AppointmentStatus nextStatus = appointment.getStatus();
        if (appointment.getStatus() == AppointmentStatus.PENDING_RESCHEDULE) {
            nextStatus = paid ? AppointmentStatus.CONFIRMED : AppointmentStatus.APPROVED_AWAITING_PAYMENT;
        }

        try {
            appointmentService.reschedule(appointmentId, reservation.doctor().getId(),
                    reservation.schedule().getId(), date, reservation.schedule().getStartTime(),
                    reservation.schedule().getEndTime(), reservation.seatNo(), nextStatus,
                    kind == Kind.VOLUNTARY);
        } catch (org.springframework.dao.DataIntegrityViolationException exception) {
            throw slotReservationService.translateConstraintViolation(exception);
        }

        java.time.LocalDate oldDate = appointment.getDate();
        java.time.LocalTime oldTime = appointment.getTime();
        appointment.setDoctorId(reservation.doctor().getId());
        appointment.setDoctorName(reservation.doctor().getName());
        appointment.setScheduleId(reservation.schedule().getId());
        appointment.setDate(date);
        appointment.setTime(reservation.schedule().getStartTime());
        appointment.setEndTime(reservation.schedule().getEndTime());
        appointment.setSeatNo(reservation.seatNo());
        appointment.setStatus(nextStatus);
        appointment.setRescheduleReason(null);
        appointment.setRescheduleRequestedAt(null);
        if (kind == Kind.VOLUNTARY) appointment.setRescheduleCount(appointment.getRescheduleCount() + 1);

        LocalDateTime now = clinicTime.nowDateTime();
        if (paid) {
            queueDao.deleteByAppointmentId(appointmentId);
            queueService.createQueueEntry(appointmentId, reservation.doctor().getId(), date);
        }
        saveEvent(appointment, RESCHEDULED, actor.role(), actor.userId(), now,
                oldDate, oldTime, date, reservation.schedule().getStartTime(), null);
        notificationDao.save(Notification.builder()
                .userId(appointment.getPatientId())
                .message("Your appointment was moved to " + date + " "
                        + reservation.schedule().getStartTime() + " with " + reservation.doctor().getName())
                .read(false)
                .build());
    }

    @Transactional
    public void markRefunded(Integer orderId, Integer receptionistId) {
        PaymentOrder order = paymentOrderDao.lockById(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (order.getOrderType() != CommerceOrderType.APPOINTMENT
                || order.getRefundStatus() != RefundStatus.REQUESTED) {
            throw new IllegalStateException("This refund is not awaiting processing.");
        }
        Appointment appointment = appointmentService.lockById(order.getReferenceId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        LocalDateTime now = clinicTime.nowDateTime();
        if (!paymentOrderDao.markRefunded(orderId, now)) {
            throw new IllegalStateException("This refund is not awaiting processing.");
        }
        logger.info("Refund marked as refunded; orderId={}", orderId);
        saveEvent(appointment, REFUNDED, Actor.Role.RECEPTIONIST, receptionistId, now,
                appointment.getDate(), appointment.getTime(), null, null, "Refund marked as completed.");
        notificationDao.save(Notification.builder()
                .userId(order.getPatientId())
                .message("The clinic has marked your refund as completed.")
                .read(false)
                .build());
    }

    /** Called while PaymentOrderService holds the order lock and has locked this appointment. */
    @Transactional
    public void requestRefundForLatePayment(PaymentOrder order, Appointment appointment) {
        requestRefund(order, appointment, Actor.Role.SYSTEM, null, clinicTime.nowDateTime(),
                "Payment settled after the appointment was cancelled");
    }

    private void requestRefund(PaymentOrder order, Appointment appointment, Actor.Role actorRole,
                              Integer actorId, LocalDateTime now, String note) {
        if (!paymentOrderDao.markRefundRequested(order.getId(), now)) return;
        logger.info("Refund requested; orderId={}", order.getId());
        saveEvent(appointment, REFUND_REQUESTED, actorRole, actorId, now,
                appointment.getDate(), appointment.getTime(), null, null, note);
        notificationDao.save(Notification.builder()
                .userId(appointment.getPatientId())
                .message(REFUND_NOTICE)
                .read(false)
                .build());
    }

    private void saveEvent(Appointment appointment, String eventType, Actor.Role actorRole,
                           Integer actorId, LocalDateTime createdAt, java.time.LocalDate fromDate,
                           java.time.LocalTime fromTime, java.time.LocalDate toDate,
                           java.time.LocalTime toTime, String note) {
        eventDao.save(AppointmentEvent.builder()
                .appointmentId(appointment.getId())
                .eventType(eventType)
                .actorRole(actorRole.name())
                .actorId(actorId)
                .fromDate(fromDate)
                .fromTime(fromTime)
                .toDate(toDate)
                .toTime(toTime)
                .note(note)
                .createdAt(createdAt)
                .build());
    }

    public enum Kind { VOLUNTARY, FORCED }

    private String normalizeReason(String reason) {
        if (reason == null || reason.isBlank()) return null;
        String trimmed = reason.trim();
        if (trimmed.length() > 200) {
            throw new IllegalArgumentException("Cancellation reason must be 200 characters or fewer.");
        }
        return trimmed;
    }
}
