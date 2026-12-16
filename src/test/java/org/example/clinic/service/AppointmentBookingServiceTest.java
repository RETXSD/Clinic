package org.example.clinic.service;

import org.example.clinic.config.ClinicTime;
import org.example.clinic.dao.DoctorScheduleDao;
import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.AppointmentType;
import org.example.clinic.entity.DayOfWeek;
import org.example.clinic.entity.Doctor;
import org.example.clinic.entity.DoctorSchedule;
import org.example.clinic.entity.PaymentOrder;
import org.example.clinic.entity.Specialization;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Optional;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AppointmentBookingServiceTest {
    private static final int SCHEDULE_ID = 7;
    private static final int DOCTOR_ID = 11;
    private static final int PATIENT_ID = 5;
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 14); // Monday
    private static final LocalDate TOMORROW = TODAY.plusDays(1);
    private static final LocalTime START = LocalTime.of(10, 0);
    private static final LocalTime END = LocalTime.of(11, 0);

    @Mock private DoctorScheduleDao scheduleDao;
    @Mock private AppointmentService appointmentService;
    @Mock private DoctorService doctorService;
    @Mock private DoctorTimeOffService doctorTimeOffService;
    @Mock private PaymentOrderService paymentOrderService;

    private AppointmentBookingService bookingService;

    @BeforeEach
    void setUp() {
        ClinicTime clinicTime = new ClinicTime(
                Clock.fixed(Instant.parse("2026-12-14T02:00:00Z"), ZoneId.of("UTC")), "Asia/Jakarta");
        SlotReservationService reservationService = new SlotReservationService(
                scheduleDao, appointmentService, doctorService, doctorTimeOffService, clinicTime, 14, 2);
        bookingService = new AppointmentBookingService(reservationService, appointmentService, paymentOrderService);
    }

    @Test
    void unknownScheduleIsRejected() {
        when(scheduleDao.lockById(SCHEDULE_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> bookingService.book(appointment(), SCHEDULE_ID, TOMORROW))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Appointment slot not found.");

        verify(doctorService, never()).findById(any());
        verify(appointmentService, never()).bookAwaitingPayment(any());
    }

    @Test
    void missingDoctorIsRejected() {
        stubSchedule(schedule(DayOfWeek.TUESDAY, START, END));
        when(doctorService.findById(DOCTOR_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> bookingService.book(appointment(), SCHEDULE_ID, TOMORROW))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("no longer available");
        verify(appointmentService, never()).bookAwaitingPayment(any());
    }

    @Test
    void inactiveDoctorIsRejected() {
        stubSchedule(schedule(DayOfWeek.TUESDAY, START, END));
        when(doctorService.findById(DOCTOR_ID)).thenReturn(Optional.of(doctor(false, Specialization.GENERAL)));

        assertThatThrownBy(() -> bookingService.book(appointment(), SCHEDULE_ID, TOMORROW))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("no longer available");
        verify(appointmentService, never()).bookAwaitingPayment(any());
    }

    @Test
    void wrongOrMissingSpecializationIsRejected() {
        stubSchedule(schedule(DayOfWeek.TUESDAY, START, END));
        when(doctorService.findById(DOCTOR_ID)).thenReturn(Optional.of(doctor(true, Specialization.CARDIOLOGY)));

        assertThatThrownBy(() -> bookingService.book(appointment(), SCHEDULE_ID, TOMORROW))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("The selected doctor does not match this service.");

        Appointment missingSpecialty = appointment();
        missingSpecialty.setSpecialization(null);
        assertThatThrownBy(() -> bookingService.book(missingSpecialty, SCHEDULE_ID, TOMORROW))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("The selected doctor does not match this service.");
        verify(appointmentService, never()).bookAwaitingPayment(any());
    }

    @Test
    void bookingOnDoctorTimeOffIsRejected() {
        stubSchedule(schedule(DayOfWeek.TUESDAY, START, END));
        when(doctorService.findById(DOCTOR_ID)).thenReturn(Optional.of(doctor(true, Specialization.GENERAL)));
        when(doctorTimeOffService.isUnavailable(DOCTOR_ID, TOMORROW)).thenReturn(true);

        assertThatThrownBy(() -> bookingService.book(appointment(), SCHEDULE_ID, TOMORROW))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("The doctor is not available on this date.");
        verify(appointmentService, never()).bookAwaitingPayment(any());
    }

    @Test
    void dateMustBeWithinConfiguredHorizon() {
        stubSchedule(schedule(DayOfWeek.TUESDAY, START, END));
        when(doctorService.findById(DOCTOR_ID)).thenReturn(Optional.of(doctor(true, Specialization.GENERAL)));

        for (LocalDate rejectedDate : new LocalDate[]{null, TODAY.minusDays(1), TODAY.plusDays(14)}) {
            assertThatThrownBy(() -> bookingService.book(appointment(), SCHEDULE_ID, rejectedDate))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Please choose a date within the available booking period.");
        }
        verify(appointmentService, never()).bookAwaitingPayment(any());
    }

    @Test
    void dateMustMatchScheduleWeekday() {
        stubSchedule(schedule(START, END)); // Tuesday appointment vs Monday schedule
        when(doctorService.findById(DOCTOR_ID)).thenReturn(Optional.of(doctor(true, Specialization.GENERAL)));

        assertThatThrownBy(() -> bookingService.book(appointment(), SCHEDULE_ID, TOMORROW))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("This schedule is not available on the selected date.");
        verify(appointmentService, never()).bookAwaitingPayment(any());
    }

    @Test
    void todaySlotThatHasStartedIsRejected() {
        stubSchedule(schedule(LocalTime.of(9, 0), END)); // clinic time is 09:00
        when(doctorService.findById(DOCTOR_ID)).thenReturn(Optional.of(doctor(true, Specialization.GENERAL)));

        assertThatThrownBy(() -> bookingService.book(appointment(), SCHEDULE_ID, TODAY))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("This time slot has already started. Please choose another one.");
        verify(appointmentService, never()).hasNonCancelledPatientScheduleDate(PATIENT_ID, SCHEDULE_ID, TODAY);
    }

    @Test
    void duplicatePatientBookingIsRejectedBeforeCapacityCheck() {
        stubSchedule(schedule(DayOfWeek.TUESDAY, START, END));
        when(doctorService.findById(DOCTOR_ID)).thenReturn(Optional.of(doctor(true, Specialization.GENERAL)));
        when(appointmentService.hasNonCancelledPatientScheduleDate(PATIENT_ID, SCHEDULE_ID, TOMORROW)).thenReturn(true);

        assertThatThrownBy(() -> bookingService.book(appointment(), SCHEDULE_ID, TOMORROW))
                .isInstanceOf(IllegalStateException.class).hasMessage("You already have a booking in this time slot.");

        verify(appointmentService, never()).countNonCancelledForScheduleDate(SCHEDULE_ID, TOMORROW);
        verify(appointmentService, never()).bookAwaitingPayment(any());
    }

    @Test
    void fullScheduleDateIsRejected() {
        stubSchedule(schedule(DayOfWeek.TUESDAY, START, END));
        when(doctorService.findById(DOCTOR_ID)).thenReturn(Optional.of(doctor(true, Specialization.GENERAL)));
        when(appointmentService.hasNonCancelledPatientScheduleDate(PATIENT_ID, SCHEDULE_ID, TOMORROW)).thenReturn(false);
        when(appointmentService.countNonCancelledForScheduleDate(SCHEDULE_ID, TOMORROW)).thenReturn(10L);

        assertThatThrownBy(() -> bookingService.book(appointment(), SCHEDULE_ID, TOMORROW))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("This time slot is full. Please choose another one.");
        verify(appointmentService, never()).bookAwaitingPayment(any());
    }

    @Test
    void choosesTheSmallestAvailableSeatAndSkipsUsedNumbers() {
        Appointment appointment = bookWithSeats(6, 3, List.of(1, 2, 4));

        assertThat(appointment.getSeatNo()).isEqualTo(3);
    }

    @Test
    void finalAvailableSeatNeverExceedsQuota() {
        Appointment appointment = bookWithSeats(3, 2, List.of(1, 2));

        assertThat(appointment.getSeatNo()).isEqualTo(3);
        assertThat(appointment.getSeatNo()).isLessThanOrEqualTo(3);
    }

    @Test
    void loweredQuotaStillFindsAFreeSeatWhenExistingSeatNumbersAreAboveIt() {
        Appointment appointment = bookWithSeats(3, 2, List.of(5, 8));

        assertThat(appointment.getSeatNo()).isEqualTo(1);
        assertThat(appointment.getSeatNo()).isLessThanOrEqualTo(3);
    }

    @Test
    void duplicateSeatConstraintBecomesFullSlotMessage() {
        prepareSuccessfulBooking(4, 0, List.of());
        when(appointmentService.bookAwaitingPayment(any()))
                .thenThrow(new org.springframework.dao.DuplicateKeyException("uq_appointment_seat"));

        assertThatThrownBy(() -> bookingService.book(appointment(), SCHEDULE_ID, TOMORROW))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("This time slot is full. Please choose another one.");
    }

    @Test
    void duplicateActivePatientSlotConstraintBecomesDuplicateBookingMessage() {
        prepareSuccessfulBooking(4, 0, List.of());
        when(appointmentService.bookAwaitingPayment(any()))
                .thenThrow(new org.springframework.dao.DataIntegrityViolationException("uq_active_patient_slot"));

        assertThatThrownBy(() -> bookingService.book(appointment(), SCHEDULE_ID, TOMORROW))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("You already have a booking in this time slot.");
    }

    @Test
    void unrelatedIntegrityViolationIsRethrownUnchanged() {
        prepareSuccessfulBooking(4, 0, List.of());
        org.springframework.dao.DataIntegrityViolationException failure =
                new org.springframework.dao.DataIntegrityViolationException("some other constraint");
        when(appointmentService.bookAwaitingPayment(any())).thenThrow(failure);

        assertThatThrownBy(() -> bookingService.book(appointment(), SCHEDULE_ID, TOMORROW))
                .isSameAs(failure);
    }

    @Test
    void thirdUnpaidBookingIsRejectedBeforeCheckingScheduleCapacity() {
        stubSchedule(schedule(DayOfWeek.TUESDAY, START, END));
        when(doctorService.findById(DOCTOR_ID)).thenReturn(Optional.of(doctor(true, Specialization.GENERAL)));
        when(appointmentService.hasNonCancelledPatientScheduleDate(PATIENT_ID, SCHEDULE_ID, TOMORROW)).thenReturn(false);
        when(appointmentService.countAwaitingPaymentByPatient(PATIENT_ID)).thenReturn(2L);

        assertThatThrownBy(() -> bookingService.book(appointment(), SCHEDULE_ID, TOMORROW))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("You have unpaid bookings. Please complete the payment or wait for them to expire before booking more.");

        verify(appointmentService).countAwaitingPaymentByPatient(PATIENT_ID);
        verify(appointmentService, never()).countNonCancelledForScheduleDate(SCHEDULE_ID, TOMORROW);
        verify(appointmentService, never()).bookAwaitingPayment(any());
    }

    @Test
    void paidAndCancelledEarlierBookingsDoNotCountAgainstUnpaidLimit() {
        stubSchedule(schedule(DayOfWeek.TUESDAY, START, END));
        when(doctorService.findById(DOCTOR_ID)).thenReturn(Optional.of(doctor(true, Specialization.GENERAL)));
        when(appointmentService.hasNonCancelledPatientScheduleDate(PATIENT_ID, SCHEDULE_ID, TOMORROW)).thenReturn(false);
        when(appointmentService.countAwaitingPaymentByPatient(PATIENT_ID)).thenReturn(0L);
        when(appointmentService.countNonCancelledForScheduleDate(SCHEDULE_ID, TOMORROW)).thenReturn(9L);
        when(paymentOrderService.createAppointmentOrder(42)).thenReturn(PaymentOrder.builder().id(99).build());

        bookingService.book(appointment(), SCHEDULE_ID, TOMORROW);

        verify(appointmentService).countAwaitingPaymentByPatient(PATIENT_ID);
        verify(appointmentService).bookAwaitingPayment(any());
    }

    @Test
    void successAssignsDoctorScheduleTimesAndCreatesPaymentOrder() {
        Appointment appointment = appointment();
        PaymentOrder expectedOrder = PaymentOrder.builder().id(99).build();
        stubSchedule(schedule(DayOfWeek.TUESDAY, START, END));
        when(doctorService.findById(DOCTOR_ID)).thenReturn(Optional.of(doctor(true, Specialization.GENERAL)));
        when(appointmentService.hasNonCancelledPatientScheduleDate(PATIENT_ID, SCHEDULE_ID, TOMORROW)).thenReturn(false);
        when(appointmentService.countAwaitingPaymentByPatient(PATIENT_ID)).thenReturn(1L);
        when(appointmentService.countNonCancelledForScheduleDate(SCHEDULE_ID, TOMORROW)).thenReturn(9L);
        when(paymentOrderService.createAppointmentOrder(42)).thenReturn(expectedOrder);

        PaymentOrder result = bookingService.book(appointment, SCHEDULE_ID, TOMORROW);

        assertThat(result).isSameAs(expectedOrder);
        assertThat(appointment.getDoctorId()).isEqualTo(DOCTOR_ID);
        assertThat(appointment.getScheduleId()).isEqualTo(SCHEDULE_ID);
        assertThat(appointment.getDate()).isEqualTo(TOMORROW);
        assertThat(appointment.getTime()).isEqualTo(START);
        assertThat(appointment.getEndTime()).isEqualTo(END);
        assertThat(appointment.getSeatNo()).isEqualTo(1);
        InOrder calls = inOrder(appointmentService, paymentOrderService);
        calls.verify(appointmentService).hasNonCancelledPatientScheduleDate(PATIENT_ID, SCHEDULE_ID, TOMORROW);
        calls.verify(appointmentService).countAwaitingPaymentByPatient(PATIENT_ID);
        calls.verify(appointmentService).countNonCancelledForScheduleDate(SCHEDULE_ID, TOMORROW);
        calls.verify(appointmentService).findUsedSeatNumbers(SCHEDULE_ID, TOMORROW);
        calls.verify(appointmentService).bookAwaitingPayment(appointment);
        calls.verify(paymentOrderService).createAppointmentOrder(42);
    }

    private Appointment appointment() {
        return Appointment.builder().id(42).patientId(PATIENT_ID).type(AppointmentType.SPECIALIST)
                .specialization(Specialization.GENERAL).build();
    }

    private Appointment bookWithSeats(int quota, long activeCount, List<Integer> usedSeats) {
        prepareSuccessfulBooking(quota, activeCount, usedSeats);
        when(paymentOrderService.createAppointmentOrder(42)).thenReturn(PaymentOrder.builder().id(99).build());
        Appointment appointment = appointment();
        bookingService.book(appointment, SCHEDULE_ID, TOMORROW);
        return appointment;
    }

    private void prepareSuccessfulBooking(int quota, long activeCount, List<Integer> usedSeats) {
        DoctorSchedule schedule = schedule(DayOfWeek.TUESDAY, START, END);
        schedule.setQuota(quota);
        stubSchedule(schedule);
        when(doctorService.findById(DOCTOR_ID)).thenReturn(Optional.of(doctor(true, Specialization.GENERAL)));
        when(appointmentService.hasNonCancelledPatientScheduleDate(PATIENT_ID, SCHEDULE_ID, TOMORROW)).thenReturn(false);
        when(appointmentService.countAwaitingPaymentByPatient(PATIENT_ID)).thenReturn(0L);
        when(appointmentService.countNonCancelledForScheduleDate(SCHEDULE_ID, TOMORROW)).thenReturn(activeCount);
        when(appointmentService.findUsedSeatNumbers(SCHEDULE_ID, TOMORROW)).thenReturn(usedSeats);
    }

    private Doctor doctor(boolean active, Specialization specialization) {
        return Doctor.builder().id(DOCTOR_ID).active(active).specialization(specialization).build();
    }

    private DoctorSchedule schedule(LocalTime start, LocalTime end) {
        return schedule(DayOfWeek.MONDAY, start, end);
    }

    private DoctorSchedule schedule(DayOfWeek day, LocalTime start, LocalTime end) {
        return DoctorSchedule.builder().id(SCHEDULE_ID).doctorId(DOCTOR_ID).dayOfWeek(day)
                .startTime(start).endTime(end).quota(10).build();
    }

    private void stubSchedule(DoctorSchedule schedule) {
        when(scheduleDao.lockById(SCHEDULE_ID)).thenReturn(Optional.of(schedule));
    }
}
