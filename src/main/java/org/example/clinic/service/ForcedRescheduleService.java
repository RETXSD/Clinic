package org.example.clinic.service;

import org.example.clinic.config.ClinicTime;
import org.example.clinic.dao.AppointmentEventDao;
import org.example.clinic.dao.NotificationDao;
import org.example.clinic.dao.PaymentOrderDao;
import org.example.clinic.dao.QueueDao;
import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.AppointmentEvent;
import org.example.clinic.entity.AppointmentStatus;
import org.example.clinic.entity.CommerceOrderType;
import org.example.clinic.entity.Notification;
import org.example.clinic.entity.PaymentOrder;
import org.example.clinic.entity.RescheduleReason;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class ForcedRescheduleService {
    private static final String EVENT_TYPE = "RESCHEDULE_OFFERED";

    private final PaymentOrderDao paymentOrderDao;
    private final AppointmentService appointmentService;
    private final QueueDao queueDao;
    private final RescheduleOfferService offerService;
    private final AppointmentEventDao eventDao;
    private final NotificationDao notificationDao;
    private final ClinicTime clinicTime;

    public ForcedRescheduleService(PaymentOrderDao paymentOrderDao, AppointmentService appointmentService,
                                   QueueDao queueDao, RescheduleOfferService offerService,
                                   AppointmentEventDao eventDao, NotificationDao notificationDao,
                                   ClinicTime clinicTime) {
        this.paymentOrderDao = paymentOrderDao;
        this.appointmentService = appointmentService;
        this.queueDao = queueDao;
        this.offerService = offerService;
        this.eventDao = eventDao;
        this.notificationDao = notificationDao;
        this.clinicTime = clinicTime;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void start(Integer appointmentId, RescheduleReason reason) {
        Appointment appointment = lockOrderThenAppointment(appointmentId);
        if (appointment.getStatus() != AppointmentStatus.CONFIRMED
                && appointment.getStatus() != AppointmentStatus.APPROVED_AWAITING_PAYMENT) {
            throw new IllegalStateException("This appointment does not need a forced reschedule.");
        }
        LocalDateTime now = clinicTime.nowDateTime();
        LocalDateTime originalDateTime = appointment.getDate().atTime(appointment.getTime());
        appointmentService.markPendingReschedule(appointmentId, reason, now);
        appointment.setStatus(AppointmentStatus.PENDING_RESCHEDULE);
        appointment.setSeatNo(null);
        appointment.setRescheduleReason(reason);
        appointment.setRescheduleRequestedAt(now);
        queueDao.deleteByAppointmentId(appointmentId);
        writeOffers(appointment, reason, now, originalDateTime);
    }

    /** Refreshes stale offers after the failed accept transaction has rolled back. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void refreshOffers(Integer appointmentId, Integer staleOfferId) {
        Appointment appointment = lockOrderThenAppointment(appointmentId);
        if (appointment.getStatus() != AppointmentStatus.PENDING_RESCHEDULE) return;
        if (staleOfferId != null) offerService.expireUnavailable(staleOfferId, appointmentId);
        LocalDateTime now = clinicTime.nowDateTime();
        writeOffers(appointment, appointment.getRescheduleReason(), now,
                appointment.getDate().atTime(appointment.getTime()));
    }

    private Appointment lockOrderThenAppointment(Integer appointmentId) {
        var orderReference = paymentOrderDao.findByReference(CommerceOrderType.APPOINTMENT.name(), appointmentId);
        orderReference.ifPresent(order -> paymentOrderDao.lockById(order.getId()));
        return appointmentService.lockById(appointmentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private void writeOffers(Appointment appointment, RescheduleReason reason, LocalDateTime now,
                             LocalDateTime originalDateTime) {
        List<RescheduleOfferView> offers = offerService.replaceOffers(appointment);
        eventDao.save(AppointmentEvent.builder()
                .appointmentId(appointment.getId())
                .eventType(EVENT_TYPE)
                .actorRole(Actor.Role.SYSTEM.name())
                .actorId(null)
                .fromDate(originalDateTime.toLocalDate())
                .fromTime(originalDateTime.toLocalTime())
                .note(reason == null ? null : reason.name())
                .createdAt(now)
                .build());

        String reasonText = reason == RescheduleReason.DOCTOR_ABSENT
                ? "Your doctor is unavailable on that day. " : "You could not be seen. ";
        notificationDao.save(Notification.builder()
                .userId(appointment.getPatientId())
                .message(reasonText + offerService.notificationOptions(offers))
                .read(false)
                .build());
    }
}
