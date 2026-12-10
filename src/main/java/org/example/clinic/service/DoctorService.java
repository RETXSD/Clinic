package org.example.clinic.service;

import org.example.clinic.entity.Doctor;
import org.example.clinic.entity.DoctorSchedule;
import org.example.clinic.entity.DayOfWeek;
import org.example.clinic.entity.Specialization;

import java.time.LocalTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface DoctorService {
    Doctor save(Doctor doctor);
    void update(Doctor doctor);
    void deleteById(Integer id);
    Optional<Doctor> findById(Integer id);
    Optional<Doctor> findByUserId(Integer userId);
    List<Doctor> findAll();
    List<Doctor> findAllActive();
    List<Doctor> findBySpecialization(Specialization specialization);

    // Schedule management
    void saveSchedule(DoctorSchedule schedule);
    void deleteSchedule(Integer doctorId, Integer scheduleId);
    List<DoctorSchedule> findSchedulesByDoctorId(Integer doctorId);
    Set<Integer> findDoctorIdsWithScheduleCoveringSlot(Collection<Integer> doctorIds,
                                                       DayOfWeek day, LocalTime slotStart, LocalTime slotEnd);
}
