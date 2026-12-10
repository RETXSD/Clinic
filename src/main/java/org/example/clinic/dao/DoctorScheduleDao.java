package org.example.clinic.dao;

import org.example.clinic.entity.DoctorSchedule;
import org.example.clinic.entity.DayOfWeek;

import java.util.List;

/**
 * DoctorScheduleDao — DAO Pattern interface.
 */
public interface DoctorScheduleDao extends GenericDao<DoctorSchedule, Integer> {
    List<DoctorSchedule> findByDoctorId(Integer doctorId);
    List<DoctorSchedule> findByDoctorIdAndDay(Integer doctorId, DayOfWeek day);
}
