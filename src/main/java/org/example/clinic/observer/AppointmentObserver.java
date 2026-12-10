package org.example.clinic.observer;

import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.AppointmentStatus;

/**
 * AppointmentObserver — Observer Design Pattern (interface).
 *
 * Any class that wishes to be notified of appointment status changes
 * must implement this interface and register itself with AppointmentService.
 */
public interface AppointmentObserver {

    /**
     * Called whenever an appointment's status changes.
     *
     * @param appointment  The appointment that was updated
     * @param oldStatus    The previous status
     * @param newStatus    The new status after the change
     */
    void onStatusChanged(Appointment appointment, AppointmentStatus oldStatus, AppointmentStatus newStatus);
}
