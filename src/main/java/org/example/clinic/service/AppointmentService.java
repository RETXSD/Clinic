package org.example.clinic.service;

import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.AppointmentStatus;
import org.example.clinic.dao.ScheduleDateKey;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface AppointmentService {
    Appointment book(Appointment appointment);
    Appointment bookAwaitingPayment(Appointment appointment);
    void confirm(Integer appointmentId);
    void cancel(Integer appointmentId);
    void done(Integer appointmentId);
    void requestReschedule(Integer appointmentId);
    Optional<Appointment> findById(Integer id);
    List<Appointment> findAll();
    List<Appointment> findByPatientId(Integer patientId);
    List<Appointment> findByDoctorId(Integer doctorId);
    List<Appointment> findByDateAndDoctorId(LocalDate date, Integer doctorId);
    long countUpcomingByDoctorId(Integer doctorId, LocalDate fromDate);
    Map<ScheduleDateKey, Long> countNonCancelledByScheduleAndDate(
            Collection<Integer> scheduleIds, LocalDate fromDate, LocalDate toDate);
    boolean hasNonCancelledPatientScheduleDate(Integer patientId, Integer scheduleId, LocalDate date);
    long countNonCancelledForScheduleDate(Integer scheduleId, LocalDate date);
    List<Integer> findUsedSeatNumbers(Integer scheduleId, LocalDate date);
    long countAwaitingPaymentByPatient(Integer patientId);
    List<Appointment> findByStatus(AppointmentStatus status);
    void update(Appointment appointment);
}
