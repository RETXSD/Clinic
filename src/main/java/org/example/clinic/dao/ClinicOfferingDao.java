package org.example.clinic.dao;

import org.example.clinic.entity.ClinicOffering;

import java.util.List;
import java.util.Optional;

public interface ClinicOfferingDao {
    ClinicOffering save(ClinicOffering offering);
    void update(ClinicOffering offering);
    void setActive(Integer id, boolean active);
    Optional<ClinicOffering> findById(Integer id);
    List<ClinicOffering> findAll();
    List<ClinicOffering> findAllActive();
}
