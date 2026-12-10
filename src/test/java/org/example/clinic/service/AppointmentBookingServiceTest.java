package org.example.clinic.service;

import org.example.clinic.dao.AppointmentSlotDao;
import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.AppointmentSlot;
import org.example.clinic.entity.AppointmentStatus;
import org.example.clinic.entity.AppointmentType;
import org.example.clinic.entity.Doctor;
import org.example.clinic.entity.PaymentOrder;
import org.example.clinic.entity.Specialization;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AppointmentBookingServiceTest {

    private static final Integer SLOT_ID = 7;
    private static final LocalDate FUTURE_DATE = LocalDate.of(2099, 6, 15);
    private static final LocalTime START_TIME = LocalTime.of(10, 30);

    @Mock
    private AppointmentSlotDao slotDao;
    @Mock
    private AppointmentService appointmentService;
    @Mock
    private DoctorService doctorService;
    @Mock
    private PaymentOrderService paymentOrderService;

    @InjectMocks
    private AppointmentBookingService bookingService;

    @Test
    void rejectsMissingSlot() {
        when(slotDao.lockById(SLOT_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> bookingService.book(Appointment.builder().build(), SLOT_ID, FUTURE_DATE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("slot not found");

        verify(slotDao, never()).countNonCancelledAppointments(SLOT_ID);
        verify(appointmentService, never()).bookAwaitingPayment(org.mockito.ArgumentMatchers.any());
        verify(paymentOrderService, never()).createAppointmentOrder(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void rejectsInactiveSlot() {
        when(slotDao.lockById(SLOT_ID)).thenReturn(Optional.of(slot(FUTURE_DATE, false, 2)));

        assertThatThrownBy(() -> bookingService.book(Appointment.builder().build(), SLOT_ID, FUTURE_DATE))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("no longer available");

        verify(slotDao, never()).countNonCancelledAppointments(SLOT_ID);
        verify(appointmentService, never()).bookAwaitingPayment(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void rejectsDateMismatch() {
        LocalDate selectedDate = FUTURE_DATE.plusDays(1);
        when(slotDao.lockById(SLOT_ID)).thenReturn(Optional.of(slot(FUTURE_DATE, true, 2)));

        assertThatThrownBy(() -> bookingService.book(Appointment.builder().build(), SLOT_ID, selectedDate))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("does not match");

        verify(slotDao, never()).countNonCancelledAppointments(SLOT_ID);
        verify(appointmentService, never()).bookAwaitingPayment(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void rejectsSlotInThePast() {
        LocalDate pastDate = LocalDate.of(2000, 1, 1);
        when(slotDao.lockById(SLOT_ID)).thenReturn(Optional.of(slot(pastDate, true, 2)));

        assertThatThrownBy(() -> bookingService.book(Appointment.builder().build(), SLOT_ID, pastDate))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("already passed");

        verify(slotDao, never()).countNonCancelledAppointments(SLOT_ID);
        verify(appointmentService, never()).bookAwaitingPayment(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void rejectsFullSlotWhenNonCancelledCountEqualsQuota() {
        when(slotDao.lockById(SLOT_ID)).thenReturn(Optional.of(slot(FUTURE_DATE, true, 3)));
        when(slotDao.countNonCancelledAppointments(SLOT_ID)).thenReturn(3);

        assertThatThrownBy(() -> bookingService.book(Appointment.builder().build(), SLOT_ID, FUTURE_DATE))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("slot is full");

        verify(appointmentService, never()).bookAwaitingPayment(org.mockito.ArgumentMatchers.any());
        verify(paymentOrderService, never()).createAppointmentOrder(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void setsSlotFieldsAndCreatesOrderAfterBookingAwaitingPayment() {
        Appointment appointment = Appointment.builder().id(42).type(AppointmentType.MCU).build();
        AppointmentSlot slot = slot(FUTURE_DATE, true, 2);
        slot.setId(SLOT_ID);
        PaymentOrder expectedOrder = PaymentOrder.builder().id(99).build();
        when(slotDao.lockById(SLOT_ID)).thenReturn(Optional.of(slot));
        when(slotDao.countNonCancelledAppointments(SLOT_ID)).thenReturn(1);
        when(appointmentService.bookAwaitingPayment(appointment)).thenReturn(appointment);
        when(paymentOrderService.createAppointmentOrder(42)).thenReturn(expectedOrder);

        PaymentOrder result = bookingService.book(appointment, SLOT_ID, FUTURE_DATE);

        assertThat(result).isSameAs(expectedOrder);
        assertThat(appointment.getSlotId()).isEqualTo(SLOT_ID);
        assertThat(appointment.getDate()).isEqualTo(FUTURE_DATE);
        assertThat(appointment.getTime()).isEqualTo(START_TIME);
        InOrder order = inOrder(appointmentService, paymentOrderService);
        order.verify(appointmentService).bookAwaitingPayment(appointment);
        order.verify(paymentOrderService).createAppointmentOrder(42);
    }

    @Test
    void assignsSpecialistDoctorWithFewestNonCancelledAppointmentsThatDay() {
        LocalDate otherDate = FUTURE_DATE.plusDays(1);
        Doctor busierDoctor = doctor(10, Specialization.CARDIOLOGY);
        Doctor lessBusyDoctor = doctor(11, Specialization.CARDIOLOGY);
        Doctor differentSpecialty = doctor(12, Specialization.GENERAL);
        Appointment appointment = Appointment.builder().id(42).type(AppointmentType.SPECIALIST)
                .specialization(Specialization.CARDIOLOGY).build();
        AppointmentSlot slot = slot(FUTURE_DATE, true, 4);
        slot.setId(SLOT_ID);
        when(slotDao.lockById(SLOT_ID)).thenReturn(Optional.of(slot));
        when(slotDao.countNonCancelledAppointments(SLOT_ID)).thenReturn(0);
        when(doctorService.findAllActive()).thenReturn(List.of(busierDoctor, lessBusyDoctor, differentSpecialty));
        when(appointmentService.findByDoctorId(10)).thenReturn(List.of(
                appointmentOn(FUTURE_DATE, AppointmentStatus.CONFIRMED),
                appointmentOn(FUTURE_DATE, AppointmentStatus.DONE),
                appointmentOn(FUTURE_DATE, AppointmentStatus.CANCELLED)));
        when(appointmentService.findByDoctorId(11)).thenReturn(List.of(
                appointmentOn(FUTURE_DATE, AppointmentStatus.CONFIRMED),
                appointmentOn(otherDate, AppointmentStatus.DONE)));
        when(appointmentService.bookAwaitingPayment(appointment)).thenReturn(appointment);
        when(paymentOrderService.createAppointmentOrder(42)).thenReturn(PaymentOrder.builder().id(99).build());

        bookingService.book(appointment, SLOT_ID, FUTURE_DATE);

        assertThat(appointment.getDoctorId()).isEqualTo(11);
        verify(appointmentService, never()).findByDoctorId(12);
    }

    @Test
    void rejectsSpecialistBookingWhenNoActiveDoctorHasSpecialization() {
        Appointment appointment = Appointment.builder().id(42).type(AppointmentType.SPECIALIST)
                .specialization(Specialization.CARDIOLOGY).build();
        AppointmentSlot slot = slot(FUTURE_DATE, true, 4);
        slot.setId(SLOT_ID);
        when(slotDao.lockById(SLOT_ID)).thenReturn(Optional.of(slot));
        when(slotDao.countNonCancelledAppointments(SLOT_ID)).thenReturn(0);
        when(doctorService.findAllActive()).thenReturn(List.of(doctor(12, Specialization.GENERAL)));

        assertThatThrownBy(() -> bookingService.book(appointment, SLOT_ID, FUTURE_DATE))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("No active doctor");

        verify(appointmentService, never()).bookAwaitingPayment(org.mockito.ArgumentMatchers.any());
        verify(paymentOrderService, never()).createAppointmentOrder(org.mockito.ArgumentMatchers.any());
    }

    private AppointmentSlot slot(LocalDate date, boolean active, int quota) {
        return AppointmentSlot.builder().id(SLOT_ID).slotDate(date).startTime(START_TIME)
                .endTime(START_TIME.plusMinutes(30)).quota(quota).active(active).build();
    }

    private Doctor doctor(int id, Specialization specialization) {
        return Doctor.builder().id(id).specialization(specialization).active(true).build();
    }

    private Appointment appointmentOn(LocalDate date, AppointmentStatus status) {
        return Appointment.builder().date(date).status(status).build();
    }
}
