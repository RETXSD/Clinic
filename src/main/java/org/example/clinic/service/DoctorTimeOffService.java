package org.example.clinic.service;

import org.example.clinic.config.ClinicTime;
import org.example.clinic.dao.DoctorScheduleDao;
import org.example.clinic.dao.DoctorTimeOffDao;
import org.example.clinic.entity.DoctorTimeOff;
import org.example.clinic.entity.Doctor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class DoctorTimeOffService {
    private static final int MAX_RANGE_DAYS = 60;

    private final DoctorTimeOffDao timeOffDao;
    private final DoctorScheduleDao scheduleDao;
    private final DoctorService doctorService;
    private final AppointmentService appointmentService;
    private final ClinicTime clinicTime;

    public DoctorTimeOffService(DoctorTimeOffDao timeOffDao, DoctorScheduleDao scheduleDao,
                                DoctorService doctorService, AppointmentService appointmentService,
                                ClinicTime clinicTime) {
        this.timeOffDao = timeOffDao;
        this.scheduleDao = scheduleDao;
        this.doctorService = doctorService;
        this.appointmentService = appointmentService;
        this.clinicTime = clinicTime;
    }

    public List<DoctorTimeOff> findByDoctorId(Integer doctorId) {
        requireDoctor(doctorId);
        return timeOffDao.findByDoctorId(doctorId);
    }

    /** The returned IDs are processed only after this transaction commits and releases schedule locks. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public List<Integer> create(Integer doctorId, LocalDate dateFrom, LocalDate dateTo, String reason) {
        requireDoctor(doctorId);
        validateRange(dateFrom, dateTo);
        scheduleDao.lockIdsByDoctorId(doctorId);
        if (timeOffDao.existsOverlap(doctorId, dateFrom, dateTo)) {
            throw new IllegalStateException("This time off overlaps an existing date range.");
        }

        String cleanReason = reason == null || reason.isBlank() ? null : reason.strip();
        if (cleanReason != null && cleanReason.length() > 160) {
            throw new IllegalArgumentException("Reason must be 160 characters or fewer.");
        }
        timeOffDao.save(DoctorTimeOff.builder()
                .doctorId(doctorId)
                .dateFrom(dateFrom)
                .dateTo(dateTo)
                .reason(cleanReason)
                .createdAt(clinicTime.nowDateTime())
                .build());
        return appointmentService.findAffectedByDoctorTimeOff(doctorId, dateFrom, dateTo,
                clinicTime.today(), clinicTime.now());
    }

    public void delete(Integer doctorId, Integer timeOffId) {
        requireDoctor(doctorId);
        DoctorTimeOff timeOff = timeOffDao.findById(timeOffId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!doctorId.equals(timeOff.getDoctorId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        timeOffDao.deleteById(timeOffId);
    }

    public boolean isUnavailable(Integer doctorId, LocalDate date) {
        return date != null && timeOffDao.existsOnDate(doctorId, date);
    }

    public Set<DoctorDateKey> findUnavailableDates(Collection<Integer> doctorIds,
                                                   LocalDate fromDate, LocalDate toDate) {
        if (doctorIds == null || doctorIds.isEmpty()) return Set.of();
        Set<DoctorDateKey> unavailable = new HashSet<>();
        for (DoctorTimeOff period : timeOffDao.findOverlappingForDoctors(doctorIds, fromDate, toDate)) {
            LocalDate day = period.getDateFrom().isBefore(fromDate) ? fromDate : period.getDateFrom();
            LocalDate lastDay = period.getDateTo().isAfter(toDate) ? toDate : period.getDateTo();
            while (!day.isAfter(lastDay)) {
                unavailable.add(new DoctorDateKey(period.getDoctorId(), day));
                day = day.plusDays(1);
            }
        }
        return unavailable;
    }

    private void validateRange(LocalDate dateFrom, LocalDate dateTo) {
        if (dateFrom == null || dateTo == null) {
            throw new IllegalArgumentException("Choose a start and end date.");
        }
        if (dateTo.isBefore(dateFrom)) {
            throw new IllegalArgumentException("End date must be on or after start date.");
        }
        if (dateTo.isBefore(clinicTime.today())) {
            throw new IllegalArgumentException("End date must be today or later.");
        }
        if (ChronoUnit.DAYS.between(dateFrom, dateTo) + 1 > MAX_RANGE_DAYS) {
            throw new IllegalArgumentException("A time off range cannot exceed 60 days.");
        }
    }

    private Doctor requireDoctor(Integer doctorId) {
        return doctorService.findById(doctorId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
