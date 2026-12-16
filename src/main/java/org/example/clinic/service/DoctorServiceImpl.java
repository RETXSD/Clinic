package org.example.clinic.service;

import org.example.clinic.config.ClinicTime;
import org.example.clinic.dao.DoctorDao;
import org.example.clinic.dao.DoctorScheduleDao;
import org.example.clinic.dao.DoctorWeekdayKey;
import org.example.clinic.entity.Doctor;
import org.example.clinic.entity.DoctorSchedule;
import org.example.clinic.entity.Specialization;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.time.LocalTime;
import java.util.Map;

@Service
public class DoctorServiceImpl implements DoctorService {

    private final DoctorDao doctorDao;
    private final DoctorScheduleDao scheduleDao;
    private final AppointmentService appointmentService;
    private final ClinicTime clinicTime;

    public DoctorServiceImpl(DoctorDao doctorDao, DoctorScheduleDao scheduleDao,
                             AppointmentService appointmentService, ClinicTime clinicTime) {
        this.doctorDao = doctorDao;
        this.scheduleDao = scheduleDao;
        this.appointmentService = appointmentService;
        this.clinicTime = clinicTime;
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
        if (doctorDao.findById(id).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (appointmentService.countUpcomingByDoctorId(id, clinicTime.today()) > 0) {
            throw new IllegalStateException("This doctor has upcoming appointments. Deactivate the doctor instead, or cancel the appointments first.");
        }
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
        validateQuota(schedule.getQuota());
        if (!schedule.getEndTime().isAfter(schedule.getStartTime())) {
            throw new IllegalArgumentException("End time must be after start time.");
        }

        List<DoctorSchedule> sameDaySchedules = scheduleDao.findByDoctorIdAndDay(
                schedule.getDoctorId(), schedule.getDayOfWeek());
        boolean overlaps = sameDaySchedules.stream().anyMatch(existing ->
                schedule.getStartTime().isBefore(existing.getEndTime())
                        && existing.getStartTime().isBefore(schedule.getEndTime()));
        if (overlaps) {
            throw new IllegalArgumentException("This schedule overlaps an existing time range for that day.");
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
        if (scheduleDao.countUpcomingAppointments(scheduleId, clinicTime.today()) > 0) {
            throw new IllegalStateException("This schedule has upcoming appointments and cannot be deleted.");
        }
        scheduleDao.deleteById(scheduleId);
    }

    @Override
    public void updateScheduleQuota(Integer doctorId, Integer scheduleId, Integer quota) {
        requireDoctor(doctorId);
        validateQuota(quota);
        DoctorSchedule schedule = scheduleDao.findById(scheduleId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!doctorId.equals(schedule.getDoctorId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        scheduleDao.updateQuota(scheduleId, quota);
    }

    @Override
    public List<DoctorSchedule> findSchedulesByDoctorId(Integer doctorId) {
        requireDoctor(doctorId);
        return scheduleDao.findByDoctorId(doctorId);
    }

    @Override
    public List<DoctorSchedule> findSchedulesByDoctorIds(Collection<Integer> doctorIds) {
        return scheduleDao.findByDoctorIds(doctorIds);
    }

    @Override
    public Map<DoctorWeekdayKey, LocalTime> findLatestScheduleEndsByDoctorIds(Collection<Integer> doctorIds) {
        return scheduleDao.findLatestEndByDoctorIds(doctorIds);
    }

    private void requireDoctor(Integer doctorId) {
        doctorDao.findById(doctorId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private void validateQuota(Integer quota) {
        if (quota == null || quota < 1 || quota > 500) {
            throw new IllegalArgumentException("Patients per time range must be between 1 and 500.");
        }
    }
}
