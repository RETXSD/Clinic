package org.example.clinic.service;

import org.example.clinic.config.ClinicTime;
import org.example.clinic.dao.DoctorDao;
import org.example.clinic.dao.DoctorScheduleDao;
import org.example.clinic.dao.DoctorWeekdayKey;
import org.example.clinic.entity.DayOfWeek;
import org.example.clinic.entity.Doctor;
import org.example.clinic.entity.DoctorSchedule;
import org.example.clinic.entity.Specialization;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.time.LocalTime;
import java.time.LocalDateTime;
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
    @Transactional
    public void saveSchedule(DoctorSchedule schedule) {
        lockDoctorForScheduleChanges(schedule.getDoctorId());
        validateScheduleHours(schedule.getDayOfWeek(), schedule.getStartTime(), schedule.getEndTime());
        validateQuota(schedule.getQuota());

        List<DoctorSchedule> sameDaySchedules = scheduleDao.findByDoctorIdAndDay(
                schedule.getDoctorId(), schedule.getDayOfWeek());
        if (sameDaySchedules.stream().anyMatch(existing -> overlaps(existing, schedule.getStartTime(), schedule.getEndTime()))) {
            throw new IllegalArgumentException("This schedule overlaps an existing time range for that day.");
        }
        scheduleDao.save(schedule);
    }

    @Override
    @Transactional
    public void updateScheduleHours(Integer doctorId, Integer scheduleId, DayOfWeek day,
                                    LocalTime start, LocalTime end) {
        // Lock the schedule before the doctor to match booking and rescheduling lock order.
        DoctorSchedule schedule = scheduleDao.lockById(scheduleId)
                .filter(existing -> doctorId.equals(existing.getDoctorId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        lockDoctorForScheduleChanges(doctorId);
        validateScheduleHours(day, start, end);
        if (day == schedule.getDayOfWeek() && start.equals(schedule.getStartTime()) && end.equals(schedule.getEndTime())) {
            return;
        }
        LocalDateTime now = clinicTime.nowDateTime();
        if (scheduleDao.countUpcomingAppointments(scheduleId, now.toLocalDate()) > 0) {
            throw new IllegalStateException("This schedule has upcoming appointments. Reschedule those appointments before changing its day or time.");
        }
        // Open offers display their hours from this schedule row.
        if (scheduleDao.hasOpenRescheduleOffers(scheduleId, now)) {
            throw new IllegalStateException("This schedule has open reschedule offers. Wait for those offers to close before changing its day or time.");
        }
        if (scheduleDao.findByDoctorIdAndDay(doctorId, day).stream()
                .filter(existing -> !scheduleId.equals(existing.getId()))
                .anyMatch(existing -> overlaps(existing, start, end))) {
            throw new IllegalArgumentException("This schedule overlaps an existing time range for that day.");
        }
        schedule.setDayOfWeek(day);
        schedule.setStartTime(start);
        schedule.setEndTime(end);
        scheduleDao.update(schedule);
    }

    @Override
    @Transactional
    public int copyScheduleHours(Integer doctorId, DayOfWeek sourceDay, Collection<DayOfWeek> destinationDays) {
        lockDoctorForScheduleChanges(doctorId);
        if (sourceDay == null || destinationDays == null || destinationDays.isEmpty()
                || destinationDays.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("Choose a source day and at least one destination day.");
        }
        EnumSet<DayOfWeek> days = EnumSet.copyOf(destinationDays);
        if (days.contains(sourceDay)) {
            throw new IllegalArgumentException("Choose destination days other than the source day.");
        }
        List<DoctorSchedule> source = scheduleDao.findByDoctorIdAndDay(doctorId, sourceDay);
        if (source.isEmpty()) {
            throw new IllegalArgumentException("The source day has no hours to copy.");
        }
        List<DoctorSchedule> copies = new ArrayList<>();
        for (DayOfWeek day : days) {
            List<DoctorSchedule> destination = new ArrayList<>(scheduleDao.findByDoctorIdAndDay(doctorId, day));
            for (DoctorSchedule range : source) {
                if (destination.stream().anyMatch(existing -> existing.getStartTime().equals(range.getStartTime())
                        && existing.getEndTime().equals(range.getEndTime()))) {
                    continue;
                }
                if (destination.stream().anyMatch(existing -> overlaps(existing, range.getStartTime(), range.getEndTime()))) {
                    throw new IllegalArgumentException("The time range " + range.getStartTime() + " to "
                            + range.getEndTime() + " overlaps an existing schedule on " + day + ".");
                }
                DoctorSchedule copy = DoctorSchedule.builder()
                        .doctorId(doctorId).dayOfWeek(day).startTime(range.getStartTime()).endTime(range.getEndTime())
                        .quota(DoctorSchedule.DEFAULT_QUOTA).build();
                copies.add(copy);
                destination.add(copy);
            }
        }
        copies.forEach(scheduleDao::save);
        return copies.size();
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

    private void lockDoctorForScheduleChanges(Integer doctorId) {
        doctorDao.lockById(doctorId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private static void validateScheduleHours(DayOfWeek day, LocalTime start, LocalTime end) {
        if (start == null || end == null) {
            throw new IllegalArgumentException("Start and end times are required.");
        }
        if (day == null) {
            throw new IllegalArgumentException("Choose a valid day of the week.");
        }
        if (!end.isAfter(start)) {
            throw new IllegalArgumentException("End time must be after start time.");
        }
    }

    private static boolean overlaps(DoctorSchedule existing, LocalTime start, LocalTime end) {
        return start.isBefore(existing.getEndTime()) && existing.getStartTime().isBefore(end);
    }

    private void validateQuota(Integer quota) {
        if (quota == null || quota < 1 || quota > 500) {
            throw new IllegalArgumentException("Patients per time range must be between 1 and 500.");
        }
    }
}
