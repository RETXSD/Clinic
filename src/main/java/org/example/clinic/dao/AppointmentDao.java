package org.example.clinic.dao;

import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.AppointmentStatus;
import org.example.clinic.entity.AppointmentCancelledBy;
import org.example.clinic.entity.RescheduleReason;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * AppointmentDao — DAO Pattern interface.
 */
public interface AppointmentDao extends GenericDao<Appointment, Integer> {
    java.util.Optional<Appointment> lockById(Integer id);
    List<Appointment> findByPatientId(Integer patientId);
    List<Appointment> findByDoctorId(Integer doctorId);
    List<Appointment> findByStatus(AppointmentStatus status);
    List<Appointment> findByDateAndDoctorId(LocalDate date, Integer doctorId);
    long countUpcomingByDoctorId(Integer doctorId, LocalDate fromDate);
    Map<ScheduleDateKey, Long> countNonCancelledByScheduleAndDate(
            java.util.Collection<Integer> scheduleIds, LocalDate fromDate, LocalDate toDate);
    boolean existsNonCancelledForPatientScheduleDate(Integer patientId, Integer scheduleId, LocalDate date);
    long countNonCancelledForScheduleDate(Integer scheduleId, LocalDate date);
    List<Integer> findUsedSeatNumbers(Integer scheduleId, LocalDate date);
    boolean existsOtherNonCancelledForPatientScheduleDate(Integer patientId, Integer scheduleId,
                                                           LocalDate date, Integer excludeAppointmentId);
    long countAwaitingPaymentByPatient(Integer patientId);
    Set<ScheduleDateKey> findActiveScheduleDatesByPatient(Integer patientId, LocalDate fromDate, LocalDate toDate);
    List<Integer> findAffectedByDoctorTimeOff(Integer doctorId, LocalDate fromDate, LocalDate toDate,
                                              LocalDate today, java.time.LocalTime now);
    List<OverdueAppointmentCandidate> findConfirmedThroughDateWithQueueStatus(LocalDate throughDate);
    List<Integer> findPendingRescheduleRequestedBefore(LocalDateTime cutoff);
    List<Appointment> findAll();
    void updateStatus(Integer id, AppointmentStatus status);
    void updateCancellation(Integer id, LocalDateTime cancelledAt, AppointmentCancelledBy cancelledBy, String reason);
    void updateReschedule(Integer id, Integer doctorId, Integer scheduleId, LocalDate date,
                          java.time.LocalTime startTime, java.time.LocalTime endTime, Integer seatNo,
                          AppointmentStatus status, boolean incrementCount);
    void markPendingReschedule(Integer id, RescheduleReason reason, LocalDateTime requestedAt);
}
