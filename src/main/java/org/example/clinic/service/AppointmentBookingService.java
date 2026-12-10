package org.example.clinic.service;

import org.example.clinic.dao.AppointmentSlotDao;
import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.AppointmentSlot;
import org.example.clinic.entity.AppointmentStatus;
import org.example.clinic.entity.AppointmentType;
import org.example.clinic.entity.Doctor;
import org.example.clinic.entity.PaymentOrder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;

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
            appointment.setDoctorId(assignDoctor(appointment.getSpecialization(), appointment.getDate()));
        }
        appointmentService.bookAwaitingPayment(appointment);
        return paymentOrderService.createAppointmentOrder(appointment.getId());
    }

    private Integer assignDoctor(org.example.clinic.entity.Specialization specialization, LocalDate date) {
        List<Doctor> eligibleDoctors = doctorService.findAllActive().stream()
                .filter(doctor -> doctor.getSpecialization() == specialization)
                .toList();
        if (eligibleDoctors.isEmpty()) {
            throw new IllegalStateException("No active doctor is available for this specialization.");
        }

        return eligibleDoctors.stream()
                .min(Comparator.comparingLong(doctor -> appointmentService.findByDoctorId(doctor.getId()).stream()
                        .filter(appointment -> date.equals(appointment.getDate()))
                        .filter(appointment -> appointment.getStatus() != AppointmentStatus.CANCELLED)
                        .count()))
                .orElseThrow()
                .getId();
    }
}
