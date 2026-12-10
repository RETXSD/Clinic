package org.example.clinic.observer;

import org.example.clinic.dao.NotificationDao;
import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.AppointmentStatus;
import org.example.clinic.entity.Notification;
import org.springframework.stereotype.Component;

/**
 * NotificationObserver — Observer Design Pattern (concrete observer).
 *
 * Listens for appointment status changes and writes an in-app notification
 * to the patient whenever their appointment is updated.
 */
@Component
public class NotificationObserver implements AppointmentObserver {

    private final NotificationDao notificationDao;

    public NotificationObserver(NotificationDao notificationDao) {
        this.notificationDao = notificationDao;
    }

    @Override
    public void onStatusChanged(Appointment appointment,
                                AppointmentStatus oldStatus,
                                AppointmentStatus newStatus) {

        String message = buildMessage(appointment, oldStatus, newStatus);

        Notification notification = Notification.builder()
                .userId(appointment.getPatientId())
                .message(message)
                .read(false)
                .build();

        notificationDao.save(notification);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private String buildMessage(Appointment a, AppointmentStatus oldStatus, AppointmentStatus newStatus) {
        String date = a.getDate().toString();
        String time = a.getDisplayTime();
        return switch (newStatus) {
            case APPROVED_AWAITING_PAYMENT ->
                "Your appointment request for " + date + " at " + time + " was received. Please complete payment to confirm it.";
            case CONFIRMED ->
                "Your appointment on " + date + " at " + time + " is confirmed; payment was received.";
            case CANCELLED ->
                "Your appointment on " + date + " at " + time + " has been cancelled.";
            case PENDING_RESCHEDULE ->
                "Your appointment on " + date + " at " + time + " requires rescheduling.";
            default ->
                "Your appointment on " + date + " status changed from "
                + oldStatus.name() + " to " + newStatus.name() + ".";
        };
    }
}
