package org.example.clinic.service;

import org.example.clinic.dao.MedicineDao;
import org.example.clinic.entity.Medicine;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
public class MedicineServiceImpl implements MedicineService {

    private final MedicineDao medicineDao;

    public MedicineServiceImpl(MedicineDao medicineDao) {
        this.medicineDao = medicineDao;
    }

    @Override
    public Medicine save(Medicine medicine) {
        medicineDao.save(medicine);
        return medicine;
    }

    @Override
    public void update(Medicine medicine) {
        medicineDao.update(medicine);
    }

    @Override
    public void deleteById(Integer id) {
        medicineDao.deleteById(id);
    }

    @Override
    public Optional<Medicine> findById(Integer id) {
        return medicineDao.findById(id);
    }

    @Override
    public List<Medicine> findAll() {
        return medicineDao.findAll();
    }

    @Override
    public List<Medicine> findLowStock(int threshold) {
        return medicineDao.findLowStock(threshold);
    }

    @Override
    public void decreaseStock(Integer medicineId, int qty) {
        Medicine medicine = medicineDao.findById(medicineId)
                .orElseThrow(() -> new IllegalArgumentException("Medicine not found: " + medicineId));
        int newStock = medicine.getStock() - qty;
        if (newStock < 0) {
            throw new IllegalStateException("Insufficient stock for medicine: " + medicine.getName());
        }
        medicineDao.updateStock(medicineId, newStock);
    }
}
