package org.example.clinic.dao;

import org.example.clinic.entity.PrescriptionItem;

import java.util.List;

/**
 * PrescriptionItemDao — DAO Pattern interface.
 */
public interface PrescriptionItemDao extends GenericDao<PrescriptionItem, Integer> {
    List<PrescriptionItem> findByPrescriptionId(Integer prescriptionId);
    void deleteByPrescriptionId(Integer prescriptionId);
}
