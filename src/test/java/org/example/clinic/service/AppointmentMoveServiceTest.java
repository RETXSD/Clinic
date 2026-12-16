package org.example.clinic.service;

import org.example.clinic.config.AppointmentCancellationSettings;
import org.example.clinic.config.AppointmentRescheduleSettings;
import org.example.clinic.config.ClinicTime;
import org.example.clinic.dao.AppointmentEventDao;
import org.example.clinic.dao.DoctorDao;
import org.example.clinic.dao.DoctorScheduleDao;
import org.example.clinic.dao.NotificationDao;
import org.example.clinic.dao.PaymentOrderDao;
import org.example.clinic.dao.QueueDao;
import org.example.clinic.entity.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.DataIntegrityViolationException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Optional;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AppointmentMoveServiceTest {
    private static final int APPOINTMENT_ID = 42;
    private static final int PATIENT_ID = 9;
    private static final int ORDER_ID = 31;
    private static final int SCHEDULE_ID = 7;
    private static final int DOCTOR_ID = 14;
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 14);
    private static final LocalDate TARGET_DATE = TODAY.plusDays(1);
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 14, 9, 0);
    private static final LocalTime TARGET_START = LocalTime.of(10, 0);
    private static final LocalTime TARGET_END = LocalTime.of(11, 0);

    @Mock private PaymentOrderDao paymentOrderDao;
    @Mock private AppointmentService appointmentService;
    @Mock private DoctorScheduleDao scheduleDao;
    @Mock private DoctorService doctorService;
    @Mock private DoctorTimeOffService doctorTimeOffService;
    @Mock private QueueDao queueDao;
    @Mock private DoctorDao doctorDao;
    @Mock private AppointmentEventDao eventDao;
    @Mock private NotificationDao notificationDao;
    @Mock private ClinicTime clinicTime;

    private AppointmentChangeService service;
    private SlotReservationService reservationService;

    @BeforeEach
    void setUp() {
        org.mockito.Mockito.lenient().when(clinicTime.today()).thenReturn(TODAY);
        org.mockito.Mockito.lenient().when(clinicTime.nowDateTime()).thenReturn(NOW);
        reservationService = new SlotReservationService(scheduleDao, appointmentService, doctorService, doctorTimeOffService,
                clinicTime, 14, 2);
        service = new AppointmentChangeService(paymentOrderDao, appointmentService, queueDao,
                new QueueServiceImpl(queueDao, doctorDao), reservationService, eventDao,
                notificationDao, clinicTime, new AppointmentCancellationSettings(2),
                new AppointmentRescheduleSettings(2, 2));
    }

    @ParameterizedTest
    @MethodSource("statusKindCases")
    void statusAndMoveKindRulesAreEnforced(AppointmentStatus status, AppointmentChangeService.Kind kind,
                                           boolean allowed) {
        Appointment appointment = appointment(status);
        PaymentOrder order = order(status == AppointmentStatus.CONFIRMED
                || status == AppointmentStatus.PENDING_RESCHEDULE
                ? CommerceOrderStatus.PAID : CommerceOrderStatus.UNPAID);
        stubMove(appointment, order);

        if (allowed) {
            service.move(APPOINTMENT_ID, SCHEDULE_ID, TARGET_DATE, actor(Actor.Role.SYSTEM), kind);
            verify(appointmentService).reschedule(eq(APPOINTMENT_ID), eq(DOCTOR_ID), eq(SCHEDULE_ID),
                    eq(TARGET_DATE), eq(TARGET_START), eq(TARGET_END), eq(2), any(), eq(kind == AppointmentChangeService.Kind.VOLUNTARY));
        } else {
            assertThatThrownBy(() -> service.move(APPOINTMENT_ID, SCHEDULE_ID, TARGET_DATE,
                    actor(Actor.Role.SYSTEM), kind)).isInstanceOf(IllegalStateException.class);
            verify(appointmentService, never()).reschedule(any(), any(), any(), any(), any(), any(), any(), any(), anyBoolean());
        }
    }

    static Stream<Arguments> statusKindCases() {
        return Arrays.stream(AppointmentStatus.values()).flatMap(status -> Arrays.stream(AppointmentChangeService.Kind.values())
                .map(kind -> Arguments.of(status, kind,
                        kind == AppointmentChangeService.Kind.VOLUNTARY
                                ? status == AppointmentStatus.CONFIRMED
                                : status == AppointmentStatus.CONFIRMED
                                || status == AppointmentStatus.PENDING_RESCHEDULE
                                || status == AppointmentStatus.APPROVED_AWAITING_PAYMENT)));
    }

    @Test
    void voluntaryMoveIncrementsCountUpdatesSeatQueueEventAndNotificationButNotOrder() {
        Appointment appointment = appointment(AppointmentStatus.CONFIRMED);
        PaymentOrder order = order(CommerceOrderStatus.PAID);
        stubMove(appointment, order);

        service.move(APPOINTMENT_ID, SCHEDULE_ID, TARGET_DATE,
                actor(Actor.Role.PATIENT), AppointmentChangeService.Kind.VOLUNTARY);

        verify(appointmentService).reschedule(APPOINTMENT_ID, DOCTOR_ID, SCHEDULE_ID, TARGET_DATE,
                TARGET_START, TARGET_END, 2, AppointmentStatus.CONFIRMED, true);
        verify(queueDao).deleteByAppointmentId(APPOINTMENT_ID);
        ArgumentCaptor<Queue> queueCaptor = ArgumentCaptor.forClass(Queue.class);
        verify(queueDao).save(queueCaptor.capture());
        assertThat(queueCaptor.getValue().getDoctorId()).isEqualTo(DOCTOR_ID);
        assertThat(queueCaptor.getValue().getQueueDate()).isEqualTo(TARGET_DATE);
        assertThat(queueCaptor.getValue().getQueueNumber()).isEqualTo(8);
        ArgumentCaptor<AppointmentEvent> eventCaptor = ArgumentCaptor.forClass(AppointmentEvent.class);
        verify(eventDao).save(eventCaptor.capture());
        AppointmentEvent event = eventCaptor.getValue();
        assertThat(event.getEventType()).isEqualTo("RESCHEDULED");
        assertThat(event.getActorRole()).isEqualTo("PATIENT");
        assertThat(event.getActorId()).isEqualTo(PATIENT_ID);
        assertThat(event.getFromDate()).isEqualTo(TODAY.plusDays(2));
        assertThat(event.getFromTime()).isEqualTo(LocalTime.NOON);
        assertThat(event.getToDate()).isEqualTo(TARGET_DATE);
        assertThat(event.getToTime()).isEqualTo(TARGET_START);
        verify(notificationDao).save(org.mockito.ArgumentMatchers.argThat(notification ->
                notification.getUserId() == PATIENT_ID
                        && notification.getMessage().contains(TARGET_DATE + " " + TARGET_START)
                        && notification.getMessage().endsWith("with Dr Target")));
        verify(paymentOrderDao, never()).updateOrderStatus(any(), any(), eq(true));
        verify(paymentOrderDao, never()).markRefundRequested(any(), any());
        InOrder locks = inOrder(paymentOrderDao, appointmentService, scheduleDao, doctorDao);
        locks.verify(paymentOrderDao).lockById(ORDER_ID);
        locks.verify(appointmentService).lockById(APPOINTMENT_ID);
        locks.verify(scheduleDao).lockById(SCHEDULE_ID);
        locks.verify(doctorDao).lockById(DOCTOR_ID);
    }

    @Test
    void forcedMoveDoesNotIncrementCountAndConfirmsPaidPendingReschedule() {
        Appointment appointment = appointment(AppointmentStatus.PENDING_RESCHEDULE);
        appointment.setRescheduleCount(2);
        stubMove(appointment, order(CommerceOrderStatus.PAID));

        service.move(APPOINTMENT_ID, SCHEDULE_ID, TARGET_DATE,
                actor(Actor.Role.SYSTEM), AppointmentChangeService.Kind.FORCED);

        verify(appointmentService).reschedule(APPOINTMENT_ID, DOCTOR_ID, SCHEDULE_ID, TARGET_DATE,
                TARGET_START, TARGET_END, 2, AppointmentStatus.CONFIRMED, false);
    }

    @Test
    void forcedMoveOfUnpaidPendingRescheduleReturnsToAwaitingPayment() {
        Appointment appointment = appointment(AppointmentStatus.PENDING_RESCHEDULE);
        stubMove(appointment, order(CommerceOrderStatus.UNPAID));

        service.move(APPOINTMENT_ID, SCHEDULE_ID, TARGET_DATE,
                actor(Actor.Role.SYSTEM), AppointmentChangeService.Kind.FORCED);

        verify(appointmentService).reschedule(APPOINTMENT_ID, DOCTOR_ID, SCHEDULE_ID, TARGET_DATE,
                TARGET_START, TARGET_END, 2, AppointmentStatus.APPROVED_AWAITING_PAYMENT, false);
        verify(queueDao, never()).deleteByAppointmentId(APPOINTMENT_ID);
    }

    @Test
    void moveOnDoctorTimeOffIsRejectedByTheSharedReservationComponent() {
        Appointment appointment = appointment(AppointmentStatus.CONFIRMED);
        stubMove(appointment, order(CommerceOrderStatus.PAID));
        when(doctorTimeOffService.isUnavailable(DOCTOR_ID, TARGET_DATE)).thenReturn(true);

        assertThatThrownBy(() -> service.move(APPOINTMENT_ID, SCHEDULE_ID, TARGET_DATE,
                actor(Actor.Role.PATIENT), AppointmentChangeService.Kind.VOLUNTARY))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("The doctor is not available on this date.");
        verify(appointmentService, never()).reschedule(any(), any(), any(), any(), any(), any(), any(), any(), anyBoolean());
    }

    @Test
    void voluntaryMoveAtMaximumCountIsDenied() {
        Appointment appointment = appointment(AppointmentStatus.CONFIRMED);
        appointment.setRescheduleCount(2);
        stubMove(appointment, order(CommerceOrderStatus.PAID));

        assertThatThrownBy(() -> service.move(APPOINTMENT_ID, SCHEDULE_ID, TARGET_DATE,
                actor(Actor.Role.PATIENT), AppointmentChangeService.Kind.VOLUNTARY))
                .isInstanceOf(IllegalStateException.class).hasMessage("No changes left.");
        verify(scheduleDao, never()).lockById(any());
    }

    @Test
    void voluntaryCutoffAllowsExactBoundaryAndRejectsOneMinuteLater() {
        Appointment exact = appointment(AppointmentStatus.CONFIRMED);
        exact.setDate(TODAY);
        exact.setTime(LocalTime.of(11, 0));
        stubMove(exact, order(CommerceOrderStatus.PAID));
        service.move(APPOINTMENT_ID, SCHEDULE_ID, TARGET_DATE,
                actor(Actor.Role.PATIENT), AppointmentChangeService.Kind.VOLUNTARY);

        Appointment inside = appointment(AppointmentStatus.CONFIRMED);
        inside.setDate(TODAY);
        inside.setTime(LocalTime.of(11, 0));
        when(clinicTime.nowDateTime()).thenReturn(NOW.plusMinutes(1));
        when(appointmentService.lockById(APPOINTMENT_ID)).thenReturn(Optional.of(inside));
        assertThatThrownBy(() -> service.move(APPOINTMENT_ID, SCHEDULE_ID, TARGET_DATE,
                actor(Actor.Role.PATIENT), AppointmentChangeService.Kind.VOLUNTARY))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Rescheduling is closed within 2 hours of the appointment.");
    }

    @Test
    void movingToCurrentScheduleAndDateIsRejected() {
        Appointment appointment = appointment(AppointmentStatus.CONFIRMED);
        stubMove(appointment, order(CommerceOrderStatus.PAID));

        assertThatThrownBy(() -> service.move(APPOINTMENT_ID, appointment.getScheduleId(), appointment.getDate(),
                actor(Actor.Role.PATIENT), AppointmentChangeService.Kind.VOLUNTARY))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Please choose a different time slot.");
        verify(scheduleDao, never()).lockById(any());
    }

    @Test
    void targetSlotFullOrAlreadyBookedByPatientIsRejected() {
        Appointment appointment = appointment(AppointmentStatus.CONFIRMED);
        stubMove(appointment, order(CommerceOrderStatus.PAID));
        when(appointmentService.countNonCancelledForScheduleDate(SCHEDULE_ID, TARGET_DATE)).thenReturn(3L);
        assertThatThrownBy(() -> service.move(APPOINTMENT_ID, SCHEDULE_ID, TARGET_DATE,
                actor(Actor.Role.PATIENT), AppointmentChangeService.Kind.VOLUNTARY))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("This time slot is full. Please choose another one.");

        when(appointmentService.countNonCancelledForScheduleDate(SCHEDULE_ID, TARGET_DATE)).thenReturn(0L);
        when(appointmentService.hasOtherNonCancelledPatientScheduleDate(PATIENT_ID, SCHEDULE_ID,
                TARGET_DATE, APPOINTMENT_ID)).thenReturn(true);
        assertThatThrownBy(() -> service.move(APPOINTMENT_ID, SCHEDULE_ID, TARGET_DATE,
                actor(Actor.Role.PATIENT), AppointmentChangeService.Kind.VOLUNTARY))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("You already have a booking in this time slot.");
        verify(appointmentService, never()).reschedule(any(), any(), any(), any(), any(), any(), any(), any(), anyBoolean());
    }

    @Test
    void selectedDoctorMustBeActiveAndMatchSpecializationAndDateMustBeBookable() {
        Appointment appointment = appointment(AppointmentStatus.CONFIRMED);
        stubMove(appointment, order(CommerceOrderStatus.PAID));

        when(doctorService.findById(DOCTOR_ID)).thenReturn(Optional.of(targetDoctor(false, Specialization.GENERAL)));
        assertThatThrownBy(() -> service.move(APPOINTMENT_ID, SCHEDULE_ID, TARGET_DATE,
                actor(Actor.Role.PATIENT), AppointmentChangeService.Kind.VOLUNTARY))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("The selected doctor is no longer available.");

        when(doctorService.findById(DOCTOR_ID)).thenReturn(Optional.of(targetDoctor(true, Specialization.CARDIOLOGY)));
        assertThatThrownBy(() -> service.move(APPOINTMENT_ID, SCHEDULE_ID, TARGET_DATE,
                actor(Actor.Role.PATIENT), AppointmentChangeService.Kind.VOLUNTARY))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("The selected doctor does not match this service.");

        when(doctorService.findById(DOCTOR_ID)).thenReturn(Optional.of(targetDoctor(true, Specialization.GENERAL)));
        assertThatThrownBy(() -> service.move(APPOINTMENT_ID, SCHEDULE_ID, TODAY.plusDays(14),
                actor(Actor.Role.PATIENT), AppointmentChangeService.Kind.VOLUNTARY))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Please choose a date within the available booking period.");
        verify(appointmentService, never()).reschedule(any(), any(), any(), any(), any(), any(), any(), any(), anyBoolean());
    }

    @Test
    void activePatientConstraintUsesSharedFriendlyMessage() {
        Appointment appointment = appointment(AppointmentStatus.CONFIRMED);
        stubMove(appointment, order(CommerceOrderStatus.PAID));
        doThrow(new DataIntegrityViolationException("uq_active_patient_slot"))
                .when(appointmentService).reschedule(any(), any(), any(), any(), any(), any(), any(), any(), anyBoolean());

        assertThatThrownBy(() -> service.move(APPOINTMENT_ID, SCHEDULE_ID, TARGET_DATE,
                actor(Actor.Role.PATIENT), AppointmentChangeService.Kind.VOLUNTARY))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("You already have a booking in this time slot.");
        verify(queueDao, never()).deleteByAppointmentId(any());
    }

    private void stubMove(Appointment appointment, PaymentOrder order) {
        when(appointmentService.lockById(APPOINTMENT_ID)).thenReturn(Optional.of(appointment));
        when(paymentOrderDao.findByReference(CommerceOrderType.APPOINTMENT.name(), APPOINTMENT_ID))
                .thenReturn(order == null ? Optional.empty() : Optional.of(order));
        if (order != null) when(paymentOrderDao.lockById(ORDER_ID)).thenReturn(Optional.of(order));
        when(scheduleDao.lockById(SCHEDULE_ID)).thenReturn(Optional.of(targetSchedule()));
        when(doctorService.findById(DOCTOR_ID)).thenReturn(Optional.of(targetDoctor(true, Specialization.GENERAL)));
        when(appointmentService.hasOtherNonCancelledPatientScheduleDate(PATIENT_ID, SCHEDULE_ID,
                TARGET_DATE, APPOINTMENT_ID)).thenReturn(false);
        when(appointmentService.countNonCancelledForScheduleDate(SCHEDULE_ID, TARGET_DATE)).thenReturn(1L);
        when(appointmentService.findUsedSeatNumbers(SCHEDULE_ID, TARGET_DATE)).thenReturn(java.util.List.of(1));
        when(doctorDao.lockById(DOCTOR_ID)).thenReturn(Optional.of(DOCTOR_ID));
        when(queueDao.nextQueueNumber(DOCTOR_ID, TARGET_DATE)).thenReturn(8);
    }

    private Appointment appointment(AppointmentStatus status) {
        return Appointment.builder().id(APPOINTMENT_ID).patientId(PATIENT_ID).doctorId(3)
                .scheduleId(6).seatNo(1).date(TODAY.plusDays(2)).time(LocalTime.NOON).endTime(LocalTime.of(13, 0))
                .rescheduleCount(0).status(status).specialization(Specialization.GENERAL).build();
    }

    private DoctorSchedule targetSchedule() {
        return DoctorSchedule.builder().id(SCHEDULE_ID).doctorId(DOCTOR_ID).dayOfWeek(DayOfWeek.TUESDAY)
                .startTime(TARGET_START).endTime(TARGET_END).quota(3).build();
    }

    private Doctor targetDoctor(boolean active, Specialization specialization) {
        return Doctor.builder().id(DOCTOR_ID).name("Dr Target").active(active).specialization(specialization).build();
    }

    private PaymentOrder order(CommerceOrderStatus status) {
        return PaymentOrder.builder().id(ORDER_ID).patientId(PATIENT_ID).orderType(CommerceOrderType.APPOINTMENT)
                .referenceId(APPOINTMENT_ID).totalAmount(new BigDecimal("100.00")).status(status).build();
    }

    private Actor actor(Actor.Role role) {
        return new Actor(role, role == Actor.Role.SYSTEM ? null : PATIENT_ID);
    }
}
