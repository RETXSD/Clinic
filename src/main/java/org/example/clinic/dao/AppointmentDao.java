package org.example.clinic.dao;

import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.AppointmentStatus;

import java.time.LocalDate;
import java.util.List;

/**
 * AppointmentDao — DAO Pattern interface.
 */
public interface AppointmentDao extends GenericDao<Appointment, Integer> {
    List<Appointment> findByPatientId(Integer patientId);
    List<Appointment> findByDoctorId(Integer doctorId);
    List<Appointment> findByStatus(AppointmentStatus status);
    List<Appointment> findByDateAndDoctorId(LocalDate date, Integer doctorId);
    List<Appointment> findAll();
    void updateStatus(Integer id, AppointmentStatus status);
}
