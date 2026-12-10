package org.example.clinic.dao;

import org.example.clinic.entity.Prescription;
import org.example.clinic.entity.PrescriptionStatus;

import java.util.List;
import java.util.Optional;

/**
 * PrescriptionDao — DAO Pattern interface.
 */
public interface PrescriptionDao extends GenericDao<Prescription, Integer> {
    Optional<Prescription> findByMedicalRecordId(Integer medicalRecordId);
    List<Prescription> findByStatus(PrescriptionStatus status);
    void updateStatus(Integer id, PrescriptionStatus status, Integer processedBy);
}
