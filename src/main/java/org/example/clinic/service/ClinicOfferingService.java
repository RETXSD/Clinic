package org.example.clinic.service;

import org.example.clinic.dao.ClinicOfferingDao;
import org.example.clinic.entity.ClinicOffering;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
public class ClinicOfferingService {
    private final ClinicOfferingDao dao;

    public ClinicOfferingService(ClinicOfferingDao dao) {
        this.dao = dao;
    }

    public ClinicOffering save(ClinicOffering offering) { return dao.save(offering); }
    public void update(ClinicOffering offering) { dao.update(offering); }
    public void setActive(Integer id, boolean active) { dao.setActive(id, active); }
    public Optional<ClinicOffering> findById(Integer id) { return dao.findById(id); }
    public List<ClinicOffering> findAll() { return dao.findAll(); }
    public List<ClinicOffering> findAllActive() { return dao.findAllActive(); }
}
