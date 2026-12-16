package org.example.clinic.service;

import org.example.clinic.config.AppointmentCancellationSettings;
import org.example.clinic.config.AppointmentRescheduleSettings;
import org.example.clinic.config.ClinicTime;
import org.example.clinic.dao.AppointmentEventDao;
import org.example.clinic.dao.NotificationDao;
import org.example.clinic.dao.PaymentOrderDao;
import org.example.clinic.dao.QueueDao;
import org.example.clinic.entity.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.Optional;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AppointmentChangeServiceTest {
    private static final int APPOINTMENT_ID = 42;
    private static final int PATIENT_ID = 9;
    private static final int ORDER_ID = 31;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 14, 10, 0);
    private static final LocalDate APPOINTMENT_DATE = NOW.toLocalDate().plusDays(1);

    @Mock private PaymentOrderDao paymentOrderDao;
    @Mock private AppointmentService appointmentService;
    @Mock private QueueDao queueDao;
    @Mock private QueueService queueService;
    @Mock private SlotReservationService slotReservationService;
    @Mock private AppointmentEventDao eventDao;
    @Mock private NotificationDao notificationDao;
    @Mock private ClinicTime clinicTime;
    @Mock private AppointmentCancellationSettings cancellationSettings;
    @Mock private AppointmentRescheduleSettings rescheduleSettings;

    private AppointmentChangeService service;

    @BeforeEach
    void setUp() {
        service = new AppointmentChangeService(paymentOrderDao, appointmentService, queueDao,
                queueService, slotReservationService, eventDao, notificationDao, clinicTime,
                cancellationSettings, rescheduleSettings);
        lenient().when(clinicTime.nowDateTime()).thenReturn(NOW);
        lenient().when(cancellationSettings.cutoffHours()).thenReturn(2);
        lenient().when(paymentOrderDao.findByReference(CommerceOrderType.APPOINTMENT.name(), APPOINTMENT_ID))
                .thenReturn(Optional.empty());
    }

    @ParameterizedTest
    @MethodSource("statusActorCases")
    void cancellationRulesCoverEveryStatusAndActor(AppointmentStatus status, Actor.Role actorRole,
                                                   boolean allowed) {
        when(appointmentService.lockById(APPOINTMENT_ID)).thenReturn(Optional.of(appointment(status, APPOINTMENT_DATE, LocalTime.NOON)));

        if (allowed) {
            service.cancel(APPOINTMENT_ID, actor(actorRole), "  schedule changed  ");
            verify(appointmentService).cancel(APPOINTMENT_ID, NOW,
                    AppointmentCancelledBy.valueOf(actorRole.name()), "schedule changed");
        } else {
            assertThatThrownBy(() -> service.cancel(APPOINTMENT_ID, actor(actorRole), "reason"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("This appointment can no longer be cancelled.");
            verify(appointmentService, never()).cancel(any(), any(), any(), any());
        }
    }

    static Stream<org.junit.jupiter.params.provider.Arguments> statusActorCases() {
        return Arrays.stream(Actor.Role.values()).flatMap(actor -> Arrays.stream(AppointmentStatus.values())
                .map(status -> org.junit.jupiter.params.provider.Arguments.of(status, actor,
                        status != AppointmentStatus.CANCELLED && status != AppointmentStatus.DONE)));
    }

    @Test
    void confirmedPatientCancellationAtCutoffIsAllowed() {
        when(appointmentService.lockById(APPOINTMENT_ID)).thenReturn(Optional.of(
                appointment(AppointmentStatus.CONFIRMED, NOW.plusHours(2).toLocalDate(), NOW.plusHours(2).toLocalTime())));

        service.cancel(APPOINTMENT_ID, actor(Actor.Role.PATIENT), null);

        verify(appointmentService).cancel(APPOINTMENT_ID, NOW, AppointmentCancelledBy.PATIENT, null);
    }

    @Test
    void confirmedPatientCancellationOneMinuteInsideCutoffIsDenied() {
        when(clinicTime.nowDateTime()).thenReturn(NOW.plusMinutes(1));
        when(appointmentService.lockById(APPOINTMENT_ID)).thenReturn(Optional.of(
                appointment(AppointmentStatus.CONFIRMED, NOW.plusHours(2).toLocalDate(), NOW.plusHours(2).toLocalTime())));

        assertThatThrownBy(() -> service.cancel(APPOINTMENT_ID, actor(Actor.Role.PATIENT), null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Cancellation is closed within 2 hours of the appointment. Contact the clinic.");
        verify(appointmentService, never()).cancel(any(), any(), any(), any());
    }

    @Test
    void patientCannotCancelAnotherPatientsAppointment() {
        when(appointmentService.lockById(APPOINTMENT_ID)).thenReturn(Optional.of(
                appointment(AppointmentStatus.PENDING, APPOINTMENT_DATE, LocalTime.NOON)));

        assertThatThrownBy(() -> service.cancel(APPOINTMENT_ID, new Actor(Actor.Role.PATIENT, 100), null))
                .isInstanceOf(SecurityException.class);
    }

    @Test
    void missingAppointmentReturnsNotFound() {
        when(appointmentService.lockById(APPOINTMENT_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.cancel(APPOINTMENT_ID, actor(Actor.Role.RECEPTIONIST), null))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("404");
    }

    @Test
    void cancellingUnpaidAppointmentClearsThroughAppointmentServiceAndCancelsOrder() {
        PaymentOrder order = order(CommerceOrderStatus.UNPAID, RefundStatus.NONE);
        when(paymentOrderDao.findByReference(CommerceOrderType.APPOINTMENT.name(), APPOINTMENT_ID))
                .thenReturn(Optional.of(order));
        when(paymentOrderDao.lockById(ORDER_ID)).thenReturn(Optional.of(order));
        when(appointmentService.lockById(APPOINTMENT_ID)).thenReturn(Optional.of(
                appointment(AppointmentStatus.APPROVED_AWAITING_PAYMENT, APPOINTMENT_DATE, LocalTime.NOON)));

        service.cancel(APPOINTMENT_ID, actor(Actor.Role.PATIENT), "not needed");

        verify(appointmentService).cancel(APPOINTMENT_ID, NOW, AppointmentCancelledBy.PATIENT, "not needed");
        verify(queueDao).deleteByAppointmentId(APPOINTMENT_ID);
        verify(paymentOrderDao).updateOrderStatus(ORDER_ID, CommerceOrderStatus.CANCELLED.name(), false);
        verify(paymentOrderDao, never()).markRefundRequested(any(), any());
        ArgumentCaptor<AppointmentEvent> event = ArgumentCaptor.forClass(AppointmentEvent.class);
        verify(eventDao).save(event.capture());
        assertThat(event.getValue().getEventType()).isEqualTo("CANCELLED");
        assertThat(event.getValue().getActorRole()).isEqualTo("PATIENT");
        assertThat(event.getValue().getNote()).isEqualTo("not needed");
    }

    @Test
    void cancellingPaidAppointmentRequestsRefundOnceAndRecordsBothEvents() {
        PaymentOrder order = order(CommerceOrderStatus.PAID, RefundStatus.NONE);
        Appointment appointment = appointment(AppointmentStatus.CONFIRMED, APPOINTMENT_DATE, LocalTime.NOON);
        when(paymentOrderDao.findByReference(CommerceOrderType.APPOINTMENT.name(), APPOINTMENT_ID))
                .thenReturn(Optional.of(order));
        when(paymentOrderDao.lockById(ORDER_ID)).thenReturn(Optional.of(order));
        when(appointmentService.lockById(APPOINTMENT_ID)).thenReturn(Optional.of(appointment));
        when(paymentOrderDao.markRefundRequested(ORDER_ID, NOW)).thenReturn(true);

        service.cancel(APPOINTMENT_ID, actor(Actor.Role.RECEPTIONIST), "doctor unavailable");

        verify(paymentOrderDao).markRefundRequested(ORDER_ID, NOW);
        verify(queueDao).deleteByAppointmentId(APPOINTMENT_ID);
        verify(notificationDao).save(org.mockito.ArgumentMatchers.argThat(n -> n.getUserId() == PATIENT_ID
                && n.getMessage().equals("A refund request was created. The clinic will contact you.")));
        ArgumentCaptor<AppointmentEvent> events = ArgumentCaptor.forClass(AppointmentEvent.class);
        verify(eventDao, times(2)).save(events.capture());
        assertThat(events.getAllValues()).extracting(AppointmentEvent::getEventType)
                .containsExactly("REFUND_REQUESTED", "CANCELLED");
        assertThat(events.getAllValues()).allSatisfy(event -> {
            assertThat(event.getActorRole()).isEqualTo("RECEPTIONIST");
            assertThat(event.getActorId()).isEqualTo(4);
            assertThat(event.getFromDate()).isEqualTo(APPOINTMENT_DATE);
        });
        InOrder calls = inOrder(paymentOrderDao, appointmentService);
        calls.verify(paymentOrderDao).lockById(ORDER_ID);
        calls.verify(appointmentService).lockById(APPOINTMENT_ID);
        calls.verify(appointmentService).cancel(APPOINTMENT_ID, NOW,
                AppointmentCancelledBy.RECEPTIONIST, "doctor unavailable");
    }

    @Test
    void automaticCancellationOfUnansweredPaidRescheduleRequestsRefundAndUsesSystemActor() {
        PaymentOrder order = order(CommerceOrderStatus.PAID, RefundStatus.NONE);
        Appointment appointment = appointment(AppointmentStatus.PENDING_RESCHEDULE, APPOINTMENT_DATE, LocalTime.NOON);
        appointment.setRescheduleRequestedAt(NOW.minusDays(15));
        LocalDateTime cutoff = NOW.minusDays(14);
        when(paymentOrderDao.findByReference(CommerceOrderType.APPOINTMENT.name(), APPOINTMENT_ID))
                .thenReturn(Optional.of(order));
        when(paymentOrderDao.lockById(ORDER_ID)).thenReturn(Optional.of(order));
        when(appointmentService.lockById(APPOINTMENT_ID)).thenReturn(Optional.of(appointment));
        when(paymentOrderDao.markRefundRequested(ORDER_ID, NOW)).thenReturn(true);

        assertThat(service.cancelUnansweredReschedule(APPOINTMENT_ID, cutoff)).isTrue();

        verify(appointmentService).cancel(APPOINTMENT_ID, NOW, AppointmentCancelledBy.SYSTEM,
                "No response to reschedule offers");
        verify(paymentOrderDao).markRefundRequested(ORDER_ID, NOW);
        verify(queueDao).deleteByAppointmentId(APPOINTMENT_ID);
        verify(eventDao, times(2)).save(any());
        verify(notificationDao).save(org.mockito.ArgumentMatchers.argThat(notification ->
                notification.getMessage().equals("A refund request was created. The clinic will contact you.")));
        InOrder locks = inOrder(paymentOrderDao, appointmentService);
        locks.verify(paymentOrderDao).lockById(ORDER_ID);
        locks.verify(appointmentService).lockById(APPOINTMENT_ID);
    }

    @Test
    void automaticCancellationOfUnansweredUnpaidRescheduleCancelsOrderWithoutRefund() {
        PaymentOrder order = order(CommerceOrderStatus.UNPAID, RefundStatus.NONE);
        Appointment appointment = appointment(AppointmentStatus.PENDING_RESCHEDULE, APPOINTMENT_DATE, LocalTime.NOON);
        appointment.setRescheduleRequestedAt(NOW.minusDays(15));
        when(paymentOrderDao.findByReference(CommerceOrderType.APPOINTMENT.name(), APPOINTMENT_ID))
                .thenReturn(Optional.of(order));
        when(paymentOrderDao.lockById(ORDER_ID)).thenReturn(Optional.of(order));
        when(appointmentService.lockById(APPOINTMENT_ID)).thenReturn(Optional.of(appointment));

        assertThat(service.cancelUnansweredReschedule(APPOINTMENT_ID, NOW.minusDays(14))).isTrue();

        verify(paymentOrderDao).updateOrderStatus(ORDER_ID, CommerceOrderStatus.CANCELLED.name(), false);
        verify(paymentOrderDao, never()).markRefundRequested(any(), any());
        verify(appointmentService).cancel(APPOINTMENT_ID, NOW, AppointmentCancelledBy.SYSTEM,
                "No response to reschedule offers");
        verify(eventDao).save(org.mockito.ArgumentMatchers.argThat(event ->
                event.getEventType().equals("CANCELLED") && event.getActorRole().equals("SYSTEM")
                        && event.getNote().equals("No response to reschedule offers")));
    }

    @Test
    void automaticCancellationRechecksStatusAndRequestedTimeAfterLocks() {
        Appointment appointment = appointment(AppointmentStatus.CONFIRMED, APPOINTMENT_DATE, LocalTime.NOON);
        appointment.setRescheduleRequestedAt(NOW.minusDays(20));
        when(appointmentService.lockById(APPOINTMENT_ID)).thenReturn(Optional.of(appointment));

        assertThat(service.cancelUnansweredReschedule(APPOINTMENT_ID, NOW.minusDays(14))).isFalse();

        verify(appointmentService, never()).cancel(any(), any(), any(), any());
        verify(queueDao, never()).deleteByAppointmentId(any());
    }

    @Test
    void repeatedCancelChangesNothingAfterFirstCancellation() {
        when(appointmentService.lockById(APPOINTMENT_ID)).thenReturn(
                Optional.of(appointment(AppointmentStatus.PENDING, APPOINTMENT_DATE, LocalTime.NOON)),
                Optional.of(appointment(AppointmentStatus.CANCELLED, APPOINTMENT_DATE, LocalTime.NOON)));

        service.cancel(APPOINTMENT_ID, actor(Actor.Role.PATIENT), null);
        assertThatThrownBy(() -> service.cancel(APPOINTMENT_ID, actor(Actor.Role.PATIENT), null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("This appointment can no longer be cancelled.");

        verify(appointmentService, times(1)).cancel(APPOINTMENT_ID, NOW, AppointmentCancelledBy.PATIENT, null);
        verify(queueDao, times(1)).deleteByAppointmentId(APPOINTMENT_ID);
        verify(eventDao, times(1)).save(any());
    }

    @Test
    void longReasonIsRejectedBeforeAnyChanges() {
        when(appointmentService.lockById(APPOINTMENT_ID)).thenReturn(Optional.of(
                appointment(AppointmentStatus.PENDING, APPOINTMENT_DATE, LocalTime.NOON)));

        assertThatThrownBy(() -> service.cancel(APPOINTMENT_ID, actor(Actor.Role.PATIENT), "x".repeat(201)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Cancellation reason must be 200 characters or fewer.");
        verify(queueDao, never()).deleteByAppointmentId(any());
    }

    @Test
    void latePaymentOnCancelledAppointmentCreatesRefundRequestAndEvent() {
        PaymentOrder order = order(CommerceOrderStatus.PAID, RefundStatus.NONE);
        Appointment appointment = appointment(AppointmentStatus.CANCELLED, APPOINTMENT_DATE, LocalTime.NOON);
        when(paymentOrderDao.markRefundRequested(ORDER_ID, NOW)).thenReturn(true);

        service.requestRefundForLatePayment(order, appointment);

        verify(eventDao).save(org.mockito.ArgumentMatchers.argThat(event ->
                event.getEventType().equals("REFUND_REQUESTED")
                        && event.getActorRole().equals("SYSTEM") && event.getActorId() == null));
        verify(notificationDao).save(org.mockito.ArgumentMatchers.argThat(n -> n.getUserId() == PATIENT_ID));
    }

    @Test
    void receptionistMarksRequestedRefundCompleteAndNotifiesPatient() {
        PaymentOrder order = order(CommerceOrderStatus.PAID, RefundStatus.REQUESTED);
        when(paymentOrderDao.lockById(ORDER_ID)).thenReturn(Optional.of(order));
        when(appointmentService.lockById(APPOINTMENT_ID)).thenReturn(Optional.of(
                appointment(AppointmentStatus.CANCELLED, APPOINTMENT_DATE, LocalTime.NOON)));
        when(paymentOrderDao.markRefunded(ORDER_ID, NOW)).thenReturn(true);

        service.markRefunded(ORDER_ID, 4);

        verify(paymentOrderDao).markRefunded(ORDER_ID, NOW);
        verify(eventDao).save(org.mockito.ArgumentMatchers.argThat(event ->
                event.getEventType().equals("REFUNDED") && event.getActorRole().equals("RECEPTIONIST")
                        && event.getActorId() == 4));
        verify(notificationDao).save(org.mockito.ArgumentMatchers.argThat(n -> n.getUserId() == PATIENT_ID
                && n.getMessage().contains("marked your refund as completed")));
        InOrder calls = inOrder(paymentOrderDao, appointmentService);
        calls.verify(paymentOrderDao).lockById(ORDER_ID);
        calls.verify(appointmentService).lockById(APPOINTMENT_ID);
    }

    @Test
    void refundCannotBeMarkedCompleteTwice() {
        when(paymentOrderDao.lockById(ORDER_ID)).thenReturn(Optional.of(order(CommerceOrderStatus.PAID, RefundStatus.REFUNDED)));

        assertThatThrownBy(() -> service.markRefunded(ORDER_ID, 4))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("This refund is not awaiting processing.");
        verify(appointmentService, never()).lockById(any());
    }

    private Actor actor(Actor.Role role) {
        return new Actor(role, role == Actor.Role.SYSTEM ? null : role == Actor.Role.PATIENT ? PATIENT_ID : 4);
    }

    private static Appointment appointment(AppointmentStatus status, LocalDate date, LocalTime time) {
        return Appointment.builder().id(APPOINTMENT_ID).patientId(PATIENT_ID).doctorId(3)
                .date(date).time(time).scheduleId(6).seatNo(1).status(status).build();
    }

    private static PaymentOrder order(CommerceOrderStatus status, RefundStatus refundStatus) {
        return PaymentOrder.builder().id(ORDER_ID).patientId(PATIENT_ID)
                .orderType(CommerceOrderType.APPOINTMENT).referenceId(APPOINTMENT_ID)
                .totalAmount(new BigDecimal("100.00")).status(status).refundStatus(refundStatus).build();
    }
}
