package org.example.clinic.dao;

import org.example.clinic.entity.DoctorSchedule;
import org.example.clinic.entity.DayOfWeek;

import java.time.LocalTime;
import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * DoctorScheduleDao — DAO Pattern interface.
 */
public interface DoctorScheduleDao extends GenericDao<DoctorSchedule, Integer> {
    List<DoctorSchedule> findByDoctorId(Integer doctorId);
    List<DoctorSchedule> findByDoctorIdAndDay(Integer doctorId, DayOfWeek day);
    Set<Integer> findDoctorIdsWithScheduleCoveringSlot(Collection<Integer> doctorIds, DayOfWeek day,
                                                       LocalTime slotStart, LocalTime slotEnd);
}
