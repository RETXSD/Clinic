package org.example.clinic.service;

import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.AppointmentStatus;

import java.util.List;
import java.util.Optional;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Map;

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
    Map<Integer, Long> countActiveByDoctorForDate(LocalDate date, Collection<Integer> doctorIds);
    List<Appointment> findByStatus(AppointmentStatus status);
    void update(Appointment appointment);
}
