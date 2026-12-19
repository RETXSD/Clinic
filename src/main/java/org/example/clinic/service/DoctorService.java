package org.example.clinic.service;

import org.example.clinic.entity.Doctor;
import org.example.clinic.entity.DayOfWeek;
import org.example.clinic.entity.DoctorSchedule;
import org.example.clinic.entity.Specialization;
import org.example.clinic.dao.DoctorWeekdayKey;

import java.time.LocalTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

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
    void updateScheduleHours(Integer doctorId, Integer scheduleId, DayOfWeek day, LocalTime start, LocalTime end);
    int copyScheduleHours(Integer doctorId, DayOfWeek sourceDay, Collection<DayOfWeek> destinationDays);
    void deleteSchedule(Integer doctorId, Integer scheduleId);
    void updateScheduleQuota(Integer doctorId, Integer scheduleId, Integer quota);
    List<DoctorSchedule> findSchedulesByDoctorId(Integer doctorId);
    List<DoctorSchedule> findSchedulesByDoctorIds(Collection<Integer> doctorIds);
    Map<DoctorWeekdayKey, LocalTime> findLatestScheduleEndsByDoctorIds(Collection<Integer> doctorIds);
}
