package org.example.clinic.dao;

import org.example.clinic.entity.Medicine;

import java.util.List;

/**
 * MedicineDao — DAO Pattern interface.
 */
public interface MedicineDao extends GenericDao<Medicine, Integer> {
    List<Medicine> findLowStock(int threshold);
    void updateStock(Integer id, int newStock);
    boolean reserveStock(Integer id, int quantity);
    void releaseReservedStock(Integer id, int quantity);
    void consumeReservedStock(Integer id, int quantity);
}
