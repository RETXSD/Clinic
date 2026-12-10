package org.example.clinic.service;

import org.example.clinic.dao.DoctorDao;
import org.example.clinic.dao.DoctorScheduleDao;
import org.example.clinic.entity.DayOfWeek;
import org.example.clinic.entity.Doctor;
import org.example.clinic.entity.DoctorSchedule;
import org.example.clinic.entity.Specialization;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Service
public class DoctorServiceImpl implements DoctorService {

    private final DoctorDao doctorDao;
    private final DoctorScheduleDao scheduleDao;

    public DoctorServiceImpl(DoctorDao doctorDao, DoctorScheduleDao scheduleDao) {
        this.doctorDao = doctorDao;
        this.scheduleDao = scheduleDao;
    }

    @Override
    public Doctor save(Doctor doctor) {
        doctorDao.save(doctor);
        return doctor;
    }

    @Override
    public void update(Doctor doctor) {
        doctorDao.update(doctor);
    }

    @Override
    public void deleteById(Integer id) {
        doctorDao.deleteById(id);
    }

    @Override
    public Optional<Doctor> findById(Integer id) {
        return doctorDao.findById(id);
    }

    @Override
    public Optional<Doctor> findByUserId(Integer userId) {
        return doctorDao.findByUserId(userId);
    }

    @Override
    public List<Doctor> findAll() {
        return doctorDao.findAll();
    }

    @Override
    public List<Doctor> findAllActive() {
        return doctorDao.findAllActive();
    }

    @Override
    public List<Doctor> findBySpecialization(Specialization specialization) {
        return doctorDao.findBySpecialization(specialization);
    }

    @Override
    public void saveSchedule(DoctorSchedule schedule) {
        requireDoctor(schedule.getDoctorId());
        if (schedule.getStartTime() == null || schedule.getEndTime() == null) {
            throw new IllegalArgumentException("Start and end times are required.");
        }
        if (schedule.getDayOfWeek() == null) {
            throw new IllegalArgumentException("Choose a valid day of the week.");
        }
        if (!schedule.getEndTime().isAfter(schedule.getStartTime())) {
            throw new IllegalArgumentException("End time must be after start time.");
        }

        List<DoctorSchedule> sameDaySchedules = scheduleDao.findByDoctorIdAndDay(
                schedule.getDoctorId(), schedule.getDayOfWeek());
        boolean overlapsOrTouches = sameDaySchedules.stream().anyMatch(existing ->
                !schedule.getStartTime().isAfter(existing.getEndTime())
                        && !existing.getStartTime().isAfter(schedule.getEndTime()));
        if (overlapsOrTouches) {
            throw new IllegalArgumentException(
                    "This schedule overlaps or touches an existing row. Edit the existing row to create one longer schedule.");
        }
        scheduleDao.save(schedule);
    }

    @Override
    public void deleteSchedule(Integer doctorId, Integer scheduleId) {
        requireDoctor(doctorId);
        DoctorSchedule schedule = scheduleDao.findById(scheduleId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!doctorId.equals(schedule.getDoctorId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        scheduleDao.deleteById(scheduleId);
    }

    @Override
    public List<DoctorSchedule> findSchedulesByDoctorId(Integer doctorId) {
        requireDoctor(doctorId);
        return scheduleDao.findByDoctorId(doctorId);
    }

    @Override
    public Set<Integer> findDoctorIdsWithScheduleCoveringSlot(Collection<Integer> doctorIds,
                                                             DayOfWeek day, LocalTime slotStart,
                                                             LocalTime slotEnd) {
        return scheduleDao.findDoctorIdsWithScheduleCoveringSlot(doctorIds, day, slotStart, slotEnd);
    }

    private void requireDoctor(Integer doctorId) {
        doctorDao.findById(doctorId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
