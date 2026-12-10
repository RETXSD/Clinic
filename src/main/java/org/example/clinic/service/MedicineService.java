package org.example.clinic.service;

import org.example.clinic.entity.Medicine;

import java.util.List;
import java.util.Optional;

public interface MedicineService {
    Medicine save(Medicine medicine);
    void update(Medicine medicine);
    void deleteById(Integer id);
    Optional<Medicine> findById(Integer id);
    List<Medicine> findAll();
    List<Medicine> findLowStock(int threshold);
    void decreaseStock(Integer medicineId, int qty);
}
