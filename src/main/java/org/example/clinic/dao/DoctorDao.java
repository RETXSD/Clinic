package org.example.clinic.dao;

import org.example.clinic.entity.Doctor;
import org.example.clinic.entity.Specialization;

import java.util.List;
import java.util.Optional;

/**
 * DoctorDao — DAO Pattern interface.
 */
public interface DoctorDao extends GenericDao<Doctor, Integer> {
    List<Doctor> findBySpecialization(Specialization specialization);
    List<Doctor> findAllActive();
    Optional<Doctor> findByUserId(Integer userId);
    Optional<Integer> lockById(Integer id);
}
