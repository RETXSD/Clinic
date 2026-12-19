package org.example.clinic.dao;

import org.example.clinic.entity.DoctorSchedule;
import org.example.clinic.entity.DayOfWeek;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * DoctorScheduleDao — DAO Pattern interface.
 */
public interface DoctorScheduleDao extends GenericDao<DoctorSchedule, Integer> {
    List<DoctorSchedule> findByDoctorId(Integer doctorId);
    List<DoctorSchedule> findByDoctorIdAndDay(Integer doctorId, DayOfWeek day);
    List<DoctorSchedule> findByDoctorIds(Collection<Integer> doctorIds);
    Optional<DoctorSchedule> lockById(Integer scheduleId);
    List<Integer> lockIdsByDoctorId(Integer doctorId);
    void updateQuota(Integer scheduleId, Integer quota);
    long countUpcomingAppointments(Integer scheduleId, LocalDate fromDate);
    boolean hasOpenRescheduleOffers(Integer scheduleId, LocalDateTime now);
    Map<DoctorWeekdayKey, LocalTime> findLatestEndByDoctorIds(Collection<Integer> doctorIds);
}
