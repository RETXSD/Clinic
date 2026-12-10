package org.example.clinic.service;

import org.example.clinic.entity.MedicalRecord;
import org.example.clinic.entity.Prescription;
import org.example.clinic.entity.PrescriptionItem;
import org.example.clinic.entity.PrescriptionStatus;

import java.util.List;
import java.util.Optional;

public interface MedicalRecordService {
    MedicalRecord save(MedicalRecord record);
    MedicalRecord saveWithPrescription(MedicalRecord record, List<PrescriptionItem> items);
    MedicalRecord saveConsultation(MedicalRecord record, List<PrescriptionItem> items);
    Optional<MedicalRecord> findById(Integer id);
    Optional<MedicalRecord> findByAppointmentId(Integer appointmentId);
    List<MedicalRecord> findByDoctorId(Integer doctorId);
    List<MedicalRecord> findByPatientId(Integer patientUserId);

    // Prescription operations
    Prescription createPrescription(Integer medicalRecordId, List<PrescriptionItem> items);
    Optional<Prescription> findPrescriptionByMedicalRecordId(Integer medicalRecordId);
    List<Prescription> findPrescriptionsByStatus(PrescriptionStatus status);
    List<PrescriptionItem> findPrescriptionItems(Integer prescriptionId);
}
