package org.example.clinic.service;

import org.example.clinic.config.ClinicTime;
import org.example.clinic.dao.DoctorScheduleDao;
import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.DayOfWeek;
import org.example.clinic.entity.Doctor;
import org.example.clinic.entity.DoctorSchedule;
import org.example.clinic.entity.PaymentOrder;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;

@Service
public class AppointmentBookingService {
    private final DoctorScheduleDao scheduleDao;
    private final AppointmentService appointmentService;
    private final DoctorService doctorService;
    private final PaymentOrderService paymentOrderService;
    private final ClinicTime clinicTime;
    private final int horizonDays;
    private final int maxUnpaidPerPatient;

    public AppointmentBookingService(DoctorScheduleDao scheduleDao, AppointmentService appointmentService,
                                     DoctorService doctorService, PaymentOrderService paymentOrderService,
                                     ClinicTime clinicTime,
                                     @Value("${clinic.booking.horizon-days:14}") int horizonDays,
                                     @Value("${clinic.booking.max-unpaid-per-patient:2}") int maxUnpaidPerPatient) {
        this.scheduleDao = scheduleDao;
        this.appointmentService = appointmentService;
        this.doctorService = doctorService;
        this.paymentOrderService = paymentOrderService;
        this.clinicTime = clinicTime;
        this.horizonDays = horizonDays;
        this.maxUnpaidPerPatient = maxUnpaidPerPatient;
    }

    @Transactional
    public PaymentOrder book(Appointment appointment, Integer scheduleId, LocalDate date) {
        DoctorSchedule schedule = scheduleDao.lockById(scheduleId)
                .orElseThrow(() -> new IllegalArgumentException("Appointment slot not found."));
        Doctor doctor = doctorService.findById(schedule.getDoctorId())
                .orElseThrow(() -> new IllegalArgumentException("The selected doctor is no longer available."));
        if (!doctor.isActive()) {
            throw new IllegalArgumentException("The selected doctor is no longer available.");
        }
        if (appointment.getSpecialization() == null
                || doctor.getSpecialization() != appointment.getSpecialization()) {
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
        if (date.equals(today) && !schedule.getStartTime().isAfter(clinicTime.now())) {
            throw new IllegalArgumentException("This time slot has already started. Please choose another one.");
        }
        if (appointmentService.hasNonCancelledPatientScheduleDate(
                appointment.getPatientId(), scheduleId, date)) {
            throw new IllegalStateException("You already have a booking in this time slot.");
        }
        if (appointmentService.countAwaitingPaymentByPatient(appointment.getPatientId()) >= maxUnpaidPerPatient) {
            throw new IllegalStateException("You have unpaid bookings. Please complete the payment or wait for them to expire before booking more.");
        }
        if (appointmentService.countNonCancelledForScheduleDate(scheduleId, date) >= schedule.getQuota()) {
            throw new IllegalStateException("This time slot is full. Please choose another one.");
        }
        int seatNo = findAvailableSeat(scheduleId, date, schedule.getQuota());

        appointment.setDoctorId(doctor.getId());
        appointment.setScheduleId(schedule.getId());
        appointment.setSeatNo(seatNo);
        appointment.setDate(date);
        appointment.setTime(schedule.getStartTime());
        appointment.setEndTime(schedule.getEndTime());
        try {
            appointmentService.bookAwaitingPayment(appointment);
        } catch (DataIntegrityViolationException exception) {
            if (hasConstraint(exception, "uq_appointment_seat")) {
                throw new IllegalStateException("This time slot is full. Please choose another one.", exception);
            }
            if (hasConstraint(exception, "uq_active_patient_slot")) {
                throw new IllegalStateException("You already have a booking in this time slot.", exception);
            }
            throw exception;
        }
        return paymentOrderService.createAppointmentOrder(appointment.getId());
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
}
