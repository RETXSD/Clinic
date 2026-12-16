package org.example.clinic.service;

import org.example.clinic.dao.AppointmentDao;
import org.example.clinic.dao.ScheduleDateKey;
import org.example.clinic.dao.OverdueAppointmentCandidate;
import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.AppointmentStatus;
import org.example.clinic.entity.AppointmentCancelledBy;
import org.example.clinic.entity.RescheduleReason;
import org.example.clinic.observer.AppointmentObserver;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * AppointmentServiceImpl — Subject in the Observer Pattern.
 * Fires registered observers whenever appointment status changes.
 */
@Service
public class AppointmentServiceImpl implements AppointmentService {

    private final AppointmentDao appointmentDao;

    // Observer Pattern — list of observers registered to this subject
    private final List<AppointmentObserver> observers;

    public AppointmentServiceImpl(AppointmentDao appointmentDao,
                    List<AppointmentObserver> observers) {
        this.appointmentDao = appointmentDao;
        // Spring injects all AppointmentObserver beans automatically
        this.observers = observers != null ? observers : new ArrayList<>();
    }

    // ── Observer Pattern: notify all registered observers ────────────────────
    private void notifyObservers(Appointment appointment,
                                AppointmentStatus oldStatus,
                                AppointmentStatus newStatus) {
        for (AppointmentObserver observer : observers) {
            observer.onStatusChanged(appointment, oldStatus, newStatus);
        }
    }

    // ── CRUD / Business Operations ────────────────────────────────────────────

    @Override
    @Transactional
    public Appointment book(Appointment appointment) {
        appointment.setStatus(AppointmentStatus.PENDING);
        appointmentDao.save(appointment);
        return appointment;
    }

    @Override
    @Transactional
    public Appointment bookAwaitingPayment(Appointment appointment) {
        appointment.setStatus(AppointmentStatus.APPROVED_AWAITING_PAYMENT);
        appointmentDao.save(appointment);
        return appointment;
    }

    @Override
    @Transactional
    public void confirm(Integer appointmentId) {
        changeStatus(appointmentId, AppointmentStatus.CONFIRMED);
    }

    @Override
    @Transactional
    public void cancel(Integer appointmentId, java.time.LocalDateTime cancelledAt,
                       AppointmentCancelledBy cancelledBy, String reason) {
        Appointment appointment = appointmentDao.lockById(appointmentId)
                .orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.NOT_FOUND));
        AppointmentStatus oldStatus = appointment.getStatus();
        appointmentDao.updateCancellation(appointmentId, cancelledAt, cancelledBy, reason);
        appointment.setStatus(AppointmentStatus.CANCELLED);
        appointment.setSeatNo(null);
        appointment.setCancelledAt(cancelledAt);
        appointment.setCancelledBy(cancelledBy);
        appointment.setCancelReason(reason);
        notifyObservers(appointment, oldStatus, AppointmentStatus.CANCELLED);
    }

    @Override
    @Transactional
    public void done(Integer appointmentId) {
        changeStatus(appointmentId, AppointmentStatus.DONE);
    }

    @Override
    @Transactional
    public void requestReschedule(Integer appointmentId) {
        changeStatus(appointmentId, AppointmentStatus.PENDING_RESCHEDULE);
    }

    @Override
    @Transactional
    public void markPendingReschedule(Integer appointmentId, RescheduleReason reason,
                                      java.time.LocalDateTime requestedAt) {
        appointmentDao.markPendingReschedule(appointmentId, reason, requestedAt);
    }

    @Override
    public void update(Appointment appointment) {
        appointmentDao.update(appointment);
    }

    @Override
    public void reschedule(Integer id, Integer doctorId, Integer scheduleId, LocalDate date,
                           java.time.LocalTime startTime, java.time.LocalTime endTime, Integer seatNo,
                           AppointmentStatus status, boolean incrementCount) {
        appointmentDao.updateReschedule(id, doctorId, scheduleId, date, startTime, endTime,
                seatNo, status, incrementCount);
    }

    @Override
    public Optional<Appointment> findById(Integer id) {
        return appointmentDao.findById(id);
    }

    @Override
    public Optional<Appointment> lockById(Integer id) {
        return appointmentDao.lockById(id);
    }

    @Override
    public List<Appointment> findAll() {
        return appointmentDao.findAll();
    }

    @Override
    public List<Appointment> findByPatientId(Integer patientId) {
        return appointmentDao.findByPatientId(patientId);
    }

    @Override
    public List<Appointment> findByDoctorId(Integer doctorId) {
        return appointmentDao.findByDoctorId(doctorId);
    }

    @Override
    public List<Appointment> findByDateAndDoctorId(LocalDate date, Integer doctorId) {
        return appointmentDao.findByDateAndDoctorId(date, doctorId);
    }

    @Override
    public long countUpcomingByDoctorId(Integer doctorId, LocalDate fromDate) {
        return appointmentDao.countUpcomingByDoctorId(doctorId, fromDate);
    }

    @Override
    public Map<ScheduleDateKey, Long> countNonCancelledByScheduleAndDate(
            Collection<Integer> scheduleIds, LocalDate fromDate, LocalDate toDate) {
        return appointmentDao.countNonCancelledByScheduleAndDate(scheduleIds, fromDate, toDate);
    }

    @Override
    public boolean hasNonCancelledPatientScheduleDate(Integer patientId, Integer scheduleId, LocalDate date) {
        return appointmentDao.existsNonCancelledForPatientScheduleDate(patientId, scheduleId, date);
    }

    @Override
    public boolean hasOtherNonCancelledPatientScheduleDate(Integer patientId, Integer scheduleId,
                                                            LocalDate date, Integer excludeAppointmentId) {
        return appointmentDao.existsOtherNonCancelledForPatientScheduleDate(
                patientId, scheduleId, date, excludeAppointmentId);
    }

    @Override
    public long countNonCancelledForScheduleDate(Integer scheduleId, LocalDate date) {
        return appointmentDao.countNonCancelledForScheduleDate(scheduleId, date);
    }

    @Override
    public List<Integer> findUsedSeatNumbers(Integer scheduleId, LocalDate date) {
        return appointmentDao.findUsedSeatNumbers(scheduleId, date);
    }

    @Override
    public long countAwaitingPaymentByPatient(Integer patientId) {
        return appointmentDao.countAwaitingPaymentByPatient(patientId);
    }

    @Override
    public Set<ScheduleDateKey> findActiveScheduleDatesByPatient(Integer patientId, LocalDate fromDate,
                                                                 LocalDate toDate) {
        return appointmentDao.findActiveScheduleDatesByPatient(patientId, fromDate, toDate);
    }

    @Override
    public List<Integer> findAffectedByDoctorTimeOff(Integer doctorId, LocalDate fromDate, LocalDate toDate,
                                                       LocalDate today, java.time.LocalTime now) {
        return appointmentDao.findAffectedByDoctorTimeOff(doctorId, fromDate, toDate, today, now);
    }

    @Override
    public List<OverdueAppointmentCandidate> findConfirmedThroughDateWithQueueStatus(LocalDate throughDate) {
        return appointmentDao.findConfirmedThroughDateWithQueueStatus(throughDate);
    }

    @Override
    public List<Integer> findPendingRescheduleRequestedBefore(LocalDateTime cutoff) {
        return appointmentDao.findPendingRescheduleRequestedBefore(cutoff);
    }

    @Override
    public List<Appointment> findByStatus(AppointmentStatus status) {
        return appointmentDao.findByStatus(status);
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private void changeStatus(Integer appointmentId, AppointmentStatus newStatus) {
        if (newStatus == AppointmentStatus.CANCELLED) {
            throw new IllegalArgumentException("Use the cancellation service to cancel an appointment.");
        }
        Appointment appointment = appointmentDao.findById(appointmentId)
                .orElseThrow(() -> new IllegalArgumentException("Appointment not found: " + appointmentId));

        AppointmentStatus oldStatus = appointment.getStatus();
        appointmentDao.updateStatus(appointmentId, newStatus);
        appointment.setStatus(newStatus);

        // Observer Pattern — fire all registered observers
        notifyObservers(appointment, oldStatus, newStatus);
    }
}
