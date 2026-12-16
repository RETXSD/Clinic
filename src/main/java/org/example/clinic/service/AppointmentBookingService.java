package org.example.clinic.service;

import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.PaymentOrder;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

@Service
public class AppointmentBookingService {
    private final SlotReservationService slotReservationService;
    private final AppointmentService appointmentService;
    private final PaymentOrderService paymentOrderService;

    public AppointmentBookingService(SlotReservationService slotReservationService,
                                     AppointmentService appointmentService,
                                     PaymentOrderService paymentOrderService) {
        this.slotReservationService = slotReservationService;
        this.appointmentService = appointmentService;
        this.paymentOrderService = paymentOrderService;
    }

    @Transactional
    public PaymentOrder book(Appointment appointment, Integer scheduleId, LocalDate date) {
        SlotReservationService.Reservation reservation = slotReservationService.reserve(
                appointment.getPatientId(), appointment.getSpecialization(), scheduleId, date, null, true);
        var schedule = reservation.schedule();

        appointment.setDoctorId(reservation.doctor().getId());
        appointment.setScheduleId(schedule.getId());
        appointment.setSeatNo(reservation.seatNo());
        appointment.setDate(date);
        appointment.setTime(schedule.getStartTime());
        appointment.setEndTime(schedule.getEndTime());
        try {
            appointmentService.bookAwaitingPayment(appointment);
        } catch (DataIntegrityViolationException exception) {
            throw slotReservationService.translateConstraintViolation(exception);
        }
        return paymentOrderService.createAppointmentOrder(appointment.getId());
    }
}
