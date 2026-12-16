package org.example.clinic.service;

import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.AppointmentStatus;
import org.example.clinic.entity.AppointmentCancelledBy;
import org.example.clinic.entity.RescheduleReason;
import org.example.clinic.dao.ScheduleDateKey;
import org.example.clinic.dao.OverdueAppointmentCandidate;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public interface AppointmentService {
    Appointment book(Appointment appointment);
    Appointment bookAwaitingPayment(Appointment appointment);
    void confirm(Integer appointmentId);
    void cancel(Integer appointmentId, LocalDateTime cancelledAt, AppointmentCancelledBy cancelledBy, String reason);
    void done(Integer appointmentId);
    void requestReschedule(Integer appointmentId);
    void markPendingReschedule(Integer appointmentId, RescheduleReason reason, LocalDateTime requestedAt);
    Optional<Appointment> findById(Integer id);
    Optional<Appointment> lockById(Integer id);
    List<Appointment> findAll();
    List<Appointment> findByPatientId(Integer patientId);
    List<Appointment> findByDoctorId(Integer doctorId);
    List<Appointment> findByDateAndDoctorId(LocalDate date, Integer doctorId);
    long countUpcomingByDoctorId(Integer doctorId, LocalDate fromDate);
    Map<ScheduleDateKey, Long> countNonCancelledByScheduleAndDate(
            Collection<Integer> scheduleIds, LocalDate fromDate, LocalDate toDate);
    boolean hasNonCancelledPatientScheduleDate(Integer patientId, Integer scheduleId, LocalDate date);
    boolean hasOtherNonCancelledPatientScheduleDate(Integer patientId, Integer scheduleId,
                                                     LocalDate date, Integer excludeAppointmentId);
    long countNonCancelledForScheduleDate(Integer scheduleId, LocalDate date);
    List<Integer> findUsedSeatNumbers(Integer scheduleId, LocalDate date);
    long countAwaitingPaymentByPatient(Integer patientId);
    Set<ScheduleDateKey> findActiveScheduleDatesByPatient(Integer patientId, LocalDate fromDate, LocalDate toDate);
    List<Integer> findAffectedByDoctorTimeOff(Integer doctorId, LocalDate fromDate, LocalDate toDate,
                                               LocalDate today, java.time.LocalTime now);
    List<OverdueAppointmentCandidate> findConfirmedThroughDateWithQueueStatus(LocalDate throughDate);
    List<Integer> findPendingRescheduleRequestedBefore(LocalDateTime cutoff);
    List<Appointment> findByStatus(AppointmentStatus status);
    void update(Appointment appointment);
    void reschedule(Integer id, Integer doctorId, Integer scheduleId, LocalDate date,
                    java.time.LocalTime startTime, java.time.LocalTime endTime, Integer seatNo,
                    AppointmentStatus status, boolean incrementCount);
}
