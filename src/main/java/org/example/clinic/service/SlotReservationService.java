package org.example.clinic.service;

import org.example.clinic.config.ClinicTime;
import org.example.clinic.dao.DoctorScheduleDao;
import org.example.clinic.entity.DayOfWeek;
import org.example.clinic.entity.Doctor;
import org.example.clinic.entity.DoctorSchedule;
import org.example.clinic.entity.Specialization;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;

@Service
public class SlotReservationService {
    private final DoctorScheduleDao scheduleDao;
    private final AppointmentService appointmentService;
    private final DoctorService doctorService;
    private final DoctorTimeOffService timeOffService;
    private final ClinicTime clinicTime;
    private final int horizonDays;
    private final int maxUnpaidPerPatient;

    public SlotReservationService(DoctorScheduleDao scheduleDao, AppointmentService appointmentService,
                                  DoctorService doctorService, DoctorTimeOffService timeOffService,
                                  ClinicTime clinicTime,
                                  @Value("${clinic.booking.horizon-days:14}") int horizonDays,
                                  @Value("${clinic.booking.max-unpaid-per-patient:2}") int maxUnpaidPerPatient) {
        this.scheduleDao = scheduleDao;
        this.appointmentService = appointmentService;
        this.doctorService = doctorService;
        this.timeOffService = timeOffService;
        this.clinicTime = clinicTime;
        this.horizonDays = horizonDays;
        this.maxUnpaidPerPatient = maxUnpaidPerPatient;
    }

    public Reservation reserve(Integer patientId, Specialization specialization, Integer scheduleId,
                               LocalDate date, Integer excludeAppointmentId, boolean enforceUnpaidLimit) {
        DoctorSchedule schedule = scheduleDao.lockById(scheduleId)
                .orElseThrow(() -> new IllegalArgumentException("Appointment slot not found."));
        Doctor doctor = doctorService.findById(schedule.getDoctorId())
                .orElseThrow(() -> new IllegalArgumentException("The selected doctor is no longer available."));
        if (!doctor.isActive()) {
            throw new IllegalArgumentException("The selected doctor is no longer available.");
        }
        if (specialization == null || doctor.getSpecialization() != specialization) {
            throw new IllegalArgumentException("The selected doctor does not match this service.");
        }

        LocalDate today = clinicTime.today();
        LocalDate lastBookableDate = today.plusDays(horizonDays - 1L);
        if (date == null || date.isBefore(today) || date.isAfter(lastBookableDate)) {
            throw new IllegalArgumentException("Please choose a date within the available booking period.");
        }
        DayOfWeek selectedDay = DayOfWeek.valueOf(date.getDayOfWeek().name());
        if (selectedDay != schedule.getDayOfWeek()) {
            throw new IllegalArgumentException("This schedule is not available on the selected date.");
        }
        if (timeOffService.isUnavailable(doctor.getId(), date)) {
            throw new IllegalStateException("The doctor is not available on this date.");
        }
        if (date.equals(today) && !schedule.getStartTime().isAfter(clinicTime.now())) {
            throw new IllegalArgumentException("This time slot has already started. Please choose another one.");
        }

        boolean duplicate = excludeAppointmentId == null
                ? appointmentService.hasNonCancelledPatientScheduleDate(patientId, scheduleId, date)
                : appointmentService.hasOtherNonCancelledPatientScheduleDate(
                        patientId, scheduleId, date, excludeAppointmentId);
        if (duplicate) {
            throw new IllegalStateException("You already have a booking in this time slot.");
        }
        if (enforceUnpaidLimit
                && appointmentService.countAwaitingPaymentByPatient(patientId) >= maxUnpaidPerPatient) {
            throw new IllegalStateException("You have unpaid bookings. Please complete the payment or wait for them to expire before booking more.");
        }
        if (appointmentService.countNonCancelledForScheduleDate(scheduleId, date) >= schedule.getQuota()) {
            throw new IllegalStateException("This time slot is full. Please choose another one.");
        }
        return new Reservation(schedule, doctor, findAvailableSeat(scheduleId, date, schedule.getQuota()));
    }

    public RuntimeException translateConstraintViolation(DataIntegrityViolationException exception) {
        if (hasConstraint(exception, "uq_appointment_seat")) {
            return new IllegalStateException("This time slot is full. Please choose another one.", exception);
        }
        if (hasConstraint(exception, "uq_active_patient_slot")) {
            return new IllegalStateException("You already have a booking in this time slot.", exception);
        }
        return exception;
    }

    private int findAvailableSeat(Integer scheduleId, LocalDate date, int quota) {
        Set<Integer> usedSeats = new HashSet<>(appointmentService.findUsedSeatNumbers(scheduleId, date));
        for (int seatNo = 1; seatNo <= quota; seatNo++) {
            if (!usedSeats.contains(seatNo)) return seatNo;
        }
        throw new IllegalStateException("This time slot is full. Please choose another one.");
    }

    private boolean hasConstraint(Throwable exception, String constraint) {
        for (Throwable current = exception; current != null; current = current.getCause()) {
            if (current.getMessage() != null && current.getMessage().contains(constraint)) return true;
        }
        return false;
    }

    public record Reservation(DoctorSchedule schedule, Doctor doctor, int seatNo) {}
}
