package org.example.clinic.service;

import org.example.clinic.config.ClinicTime;
import org.example.clinic.dao.ScheduleDateKey;
import org.example.clinic.entity.DayOfWeek;
import org.example.clinic.entity.Doctor;
import org.example.clinic.entity.DoctorSchedule;
import org.example.clinic.entity.Specialization;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class BookableSlotService {
    private final DoctorService doctorService;
    private final AppointmentService appointmentService;
    private final DoctorTimeOffService timeOffService;
    private final ClinicTime clinicTime;
    private final int horizonDays;

    public BookableSlotService(DoctorService doctorService, AppointmentService appointmentService,
                               DoctorTimeOffService timeOffService,
                               ClinicTime clinicTime,
                               @Value("${clinic.booking.horizon-days:14}") int horizonDays) {
        if (horizonDays < 1) {
            throw new IllegalArgumentException("Booking horizon must be at least one day.");
        }
        this.doctorService = doctorService;
        this.appointmentService = appointmentService;
        this.timeOffService = timeOffService;
        this.clinicTime = clinicTime;
        this.horizonDays = horizonDays;
    }

    public List<BookableSlot> findBookable(Specialization specialization) {
        if (specialization == null) return List.of();

        List<Doctor> doctors = doctorService.findAllActive().stream()
                .filter(Doctor::isActive)
                .filter(doctor -> doctor.getSpecialization() == specialization)
                .toList();
        return findForActiveDoctors(doctors);
    }

    List<BookableSlot> findForActiveDoctors(List<Doctor> doctors) {
        if (doctors.isEmpty()) return List.of();

        Map<Integer, Doctor> doctorsById = new HashMap<>();
        doctors.forEach(doctor -> doctorsById.put(doctor.getId(), doctor));
        List<Integer> doctorIds = doctors.stream().map(Doctor::getId).distinct().toList();
        List<DoctorSchedule> schedules = doctorService.findSchedulesByDoctorIds(doctorIds);
        if (schedules.isEmpty()) return List.of();

        LocalDate today = clinicTime.today();
        LocalDate lastDate = today.plusDays(horizonDays - 1L);
        LocalTime now = clinicTime.now();
        Set<DoctorDateKey> unavailableDates = timeOffService.findUnavailableDates(doctorIds, today, lastDate);
        List<SlotCandidate> candidates = new ArrayList<>();
        for (int offset = 0; offset < horizonDays; offset++) {
            LocalDate date = today.plusDays(offset);
            DayOfWeek day = DayOfWeek.valueOf(date.getDayOfWeek().name());
            for (DoctorSchedule schedule : schedules) {
                if (schedule.getDayOfWeek() != day) continue;
                if (offset == 0 && !schedule.getStartTime().isAfter(now)) continue;
                Doctor doctor = doctorsById.get(schedule.getDoctorId());
                if (doctor != null && !unavailableDates.contains(new DoctorDateKey(doctor.getId(), date))) {
                    candidates.add(new SlotCandidate(schedule, doctor, date));
                }
            }
        }
        if (candidates.isEmpty()) return List.of();

        Set<Integer> scheduleIds = new LinkedHashSet<>();
        candidates.forEach(candidate -> scheduleIds.add(candidate.schedule().getId()));
        Map<ScheduleDateKey, Long> bookedCounts = appointmentService.countNonCancelledByScheduleAndDate(
                scheduleIds, today, lastDate);

        return candidates.stream()
                .map(candidate -> {
                    DoctorSchedule schedule = candidate.schedule();
                    long remaining = schedule.getQuota() - bookedCounts.getOrDefault(
                            new ScheduleDateKey(schedule.getId(), candidate.date()), 0L);
                    return new BookableSlot(schedule.getId(), candidate.doctor().getId(), candidate.doctor().getName(),
                            candidate.date(), schedule.getStartTime(), schedule.getEndTime(), schedule.getQuota(),
                            remaining, remaining <= 0);
                })
                .sorted(Comparator.comparing(BookableSlot::date)
                        .thenComparing(BookableSlot::startTime)
                        .thenComparing(BookableSlot::doctorName, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)))
                .toList();
    }

    public int horizonDays() {
        return horizonDays;
    }

    private record SlotCandidate(DoctorSchedule schedule, Doctor doctor, LocalDate date) {}
}
