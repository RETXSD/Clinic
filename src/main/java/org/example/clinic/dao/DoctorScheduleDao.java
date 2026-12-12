package org.example.clinic.dao;

import org.example.clinic.entity.DoctorSchedule;
import org.example.clinic.entity.DayOfWeek;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * DoctorScheduleDao — DAO Pattern interface.
 */
public interface DoctorScheduleDao extends GenericDao<DoctorSchedule, Integer> {
    List<DoctorSchedule> findByDoctorId(Integer doctorId);
    List<DoctorSchedule> findByDoctorIdAndDay(Integer doctorId, DayOfWeek day);
    List<DoctorSchedule> findByDoctorIds(Collection<Integer> doctorIds);
    Optional<DoctorSchedule> lockById(Integer scheduleId);
    void updateQuota(Integer scheduleId, Integer quota);
    long countUpcomingAppointments(Integer scheduleId, LocalDate fromDate);
}
