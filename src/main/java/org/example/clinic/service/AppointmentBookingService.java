package org.example.clinic.service;

import org.example.clinic.dao.AppointmentSlotDao;
import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.AppointmentSlot;
import org.example.clinic.entity.AppointmentType;
import org.example.clinic.entity.DayOfWeek;
import org.example.clinic.entity.Doctor;
import org.example.clinic.entity.PaymentOrder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class AppointmentBookingService {
    private final AppointmentSlotDao slotDao;
    private final AppointmentService appointmentService;
    private final DoctorService doctorService;
    private final PaymentOrderService paymentOrderService;

    public AppointmentBookingService(AppointmentSlotDao slotDao, AppointmentService appointmentService,
                                     DoctorService doctorService, PaymentOrderService paymentOrderService) {
        this.slotDao = slotDao;
        this.appointmentService = appointmentService;
        this.doctorService = doctorService;
        this.paymentOrderService = paymentOrderService;
    }

    @Transactional
    public PaymentOrder book(Appointment appointment, Integer slotId, LocalDate expectedDate) {
        AppointmentSlot slot = slotDao.lockById(slotId)
                .orElseThrow(() -> new IllegalArgumentException("Appointment slot not found."));
        if (!slot.isActive()) throw new IllegalStateException("This appointment slot is no longer available.");
        if (expectedDate == null || !slot.getSlotDate().equals(expectedDate)) {
            throw new IllegalArgumentException("The selected slot does not match the chosen date.");
        }
        if (slot.getSlotDate().isBefore(LocalDate.now())
                || (slot.getSlotDate().equals(LocalDate.now())
                && !slot.getStartTime().isAfter(LocalTime.now()))) {
            throw new IllegalArgumentException("This appointment slot has already passed.");
        }

        int bookedCount = slotDao.countNonCancelledAppointments(slotId);
        if (bookedCount >= slot.getQuota()) {
            throw new IllegalStateException("This appointment slot is full. Please choose another time.");
        }

        appointment.setSlotId(slot.getId());
        appointment.setDate(slot.getSlotDate());
        appointment.setTime(slot.getStartTime());
        if (appointment.getType() == AppointmentType.SPECIALIST) {
            appointment.setDoctorId(assignDoctor(appointment.getSpecialization(), slot));
        }
        appointmentService.bookAwaitingPayment(appointment);
        return paymentOrderService.createAppointmentOrder(appointment.getId());
    }

    private Integer assignDoctor(org.example.clinic.entity.Specialization specialization, AppointmentSlot slot) {
        List<Doctor> specialistDoctors = doctorService.findAllActive().stream()
                .filter(doctor -> doctor.getSpecialization() == specialization)
                .toList();
        if (specialistDoctors.isEmpty()) {
            throw new IllegalStateException("No active doctor is available for this specialization.");
        }

        List<Integer> candidateDoctorIds = specialistDoctors.stream().map(Doctor::getId).toList();
        DayOfWeek slotDay = DayOfWeek.valueOf(slot.getSlotDate().getDayOfWeek().name());
        Set<Integer> scheduledDoctorIds = doctorService.findDoctorIdsWithScheduleCoveringSlot(
                candidateDoctorIds, slotDay, slot.getStartTime(), slot.getEndTime());
        List<Doctor> eligibleDoctors = specialistDoctors.stream()
                .filter(doctor -> scheduledDoctorIds.contains(doctor.getId()))
                .toList();
        if (eligibleDoctors.isEmpty()) {
            throw new IllegalStateException("No doctor is scheduled at this time. Please choose another slot.");
        }

        Map<Integer, Long> activeAppointmentCounts = appointmentService.countActiveByDoctorForDate(
                slot.getSlotDate(), eligibleDoctors.stream().map(Doctor::getId).toList());
        return eligibleDoctors.stream()
                .min(Comparator.comparingLong((Doctor doctor) ->
                                activeAppointmentCounts.getOrDefault(doctor.getId(), 0L))
                        .thenComparing(Doctor::getId))
                .orElseThrow()
                .getId();
    }
}
