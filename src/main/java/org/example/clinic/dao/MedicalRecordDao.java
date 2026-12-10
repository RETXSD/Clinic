package org.example.clinic.dao;

import org.example.clinic.entity.MedicalRecord;

import java.util.List;
import java.util.Optional;

/**
 * MedicalRecordDao — DAO Pattern interface.
 */
public interface MedicalRecordDao extends GenericDao<MedicalRecord, Integer> {
    Optional<MedicalRecord> findByAppointmentId(Integer appointmentId);
    List<MedicalRecord> findByDoctorId(Integer doctorId);
    List<MedicalRecord> findByPatientUserId(Integer patientUserId);
}
