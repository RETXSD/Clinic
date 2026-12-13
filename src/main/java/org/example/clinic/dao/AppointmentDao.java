package org.example.clinic.dao;

import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.AppointmentStatus;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * AppointmentDao — DAO Pattern interface.
 */
public interface AppointmentDao extends GenericDao<Appointment, Integer> {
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
    long countAwaitingPaymentByPatient(Integer patientId);
    List<Appointment> findAll();
    void updateStatus(Integer id, AppointmentStatus status);
}
