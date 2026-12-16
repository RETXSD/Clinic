package org.example.clinic.dao;

import org.example.clinic.entity.DoctorTimeOff;
import org.example.clinic.service.DoctorDateKey;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface DoctorTimeOffDao {
    void save(DoctorTimeOff timeOff);
    Optional<DoctorTimeOff> findById(Integer id);
    List<DoctorTimeOff> findByDoctorId(Integer doctorId);
    boolean existsOverlap(Integer doctorId, LocalDate dateFrom, LocalDate dateTo);
    boolean existsOnDate(Integer doctorId, LocalDate date);
    List<DoctorTimeOff> findOverlappingForDoctors(Collection<Integer> doctorIds, LocalDate dateFrom, LocalDate dateTo);
    void deleteById(Integer id);
}
