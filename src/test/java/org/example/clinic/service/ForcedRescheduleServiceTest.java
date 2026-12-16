package org.example.clinic.service;

import org.example.clinic.config.ClinicTime;
import org.example.clinic.dao.AppointmentEventDao;
import org.example.clinic.dao.NotificationDao;
import org.example.clinic.dao.PaymentOrderDao;
import org.example.clinic.dao.QueueDao;
import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.AppointmentEvent;
import org.example.clinic.entity.AppointmentStatus;
import org.example.clinic.entity.CommerceOrderType;
import org.example.clinic.entity.Notification;
import org.example.clinic.entity.PaymentOrder;
import org.example.clinic.entity.RescheduleReason;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalDateTime;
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
class ForcedRescheduleServiceTest {
    private static final int APPOINTMENT_ID = 33;
    private static final int ORDER_ID = 55;
    private static final int PATIENT_ID = 77;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 16, 10, 0);

    @Mock private PaymentOrderDao paymentOrderDao;
    @Mock private AppointmentService appointmentService;
    @Mock private QueueDao queueDao;
    @Mock private RescheduleOfferService offerService;
    @Mock private AppointmentEventDao eventDao;
    @Mock private NotificationDao notificationDao;
    @Mock private ClinicTime clinicTime;

    private ForcedRescheduleService service;

    @BeforeEach
    void setUp() {
        service = new ForcedRescheduleService(paymentOrderDao, appointmentService, queueDao,
                offerService, eventDao, notificationDao, clinicTime);
        org.mockito.Mockito.lenient().when(clinicTime.nowDateTime()).thenReturn(NOW);
        org.mockito.Mockito.lenient().when(paymentOrderDao.findByReference(CommerceOrderType.APPOINTMENT.name(), APPOINTMENT_ID))
                .thenReturn(Optional.of(PaymentOrder.builder().id(ORDER_ID).build()));
        org.mockito.Mockito.lenient().when(paymentOrderDao.lockById(ORDER_ID))
                .thenReturn(Optional.of(PaymentOrder.builder().id(ORDER_ID).build()));
    }

    @Test
    void startMarksPendingReleasesSeatQueueAndWritesExactlyOneEventAndNotification() {
        Appointment appointment = appointment(AppointmentStatus.CONFIRMED);
        when(appointmentService.lockById(APPOINTMENT_ID)).thenReturn(Optional.of(appointment));
        when(offerService.replaceOffers(appointment)).thenReturn(List.of());

        service.start(APPOINTMENT_ID, RescheduleReason.DOCTOR_ABSENT);

        InOrder locks = inOrder(paymentOrderDao, appointmentService);
        locks.verify(paymentOrderDao).lockById(ORDER_ID);
        locks.verify(appointmentService).lockById(APPOINTMENT_ID);
        verify(appointmentService).markPendingReschedule(APPOINTMENT_ID, RescheduleReason.DOCTOR_ABSENT, NOW);
        assertThat(appointment.getStatus()).isEqualTo(AppointmentStatus.PENDING_RESCHEDULE);
        assertThat(appointment.getSeatNo()).isNull();
        assertThat(appointment.getRescheduleReason()).isEqualTo(RescheduleReason.DOCTOR_ABSENT);
        verify(queueDao).deleteByAppointmentId(APPOINTMENT_ID);
        verify(eventDao).save(org.mockito.ArgumentMatchers.any(AppointmentEvent.class));
        verify(notificationDao).save(org.mockito.ArgumentMatchers.any(Notification.class));
        verify(eventDao, org.mockito.Mockito.times(1)).save(org.mockito.ArgumentMatchers.any());
        verify(notificationDao, org.mockito.Mockito.times(1)).save(org.mockito.ArgumentMatchers.any());
        ArgumentCaptor<Notification> notification = ArgumentCaptor.forClass(Notification.class);
        verify(notificationDao).save(notification.capture());
        assertThat(notification.getValue().getMessage()).contains("Your doctor is unavailable on that day.")
                .contains("No slot is available right now.");
    }

    @Test
    void startForAwaitingPaymentAlsoMarksPendingWithoutNotifyingThroughAppointmentObserver() {
        Appointment appointment = appointment(AppointmentStatus.APPROVED_AWAITING_PAYMENT);
        when(appointmentService.lockById(APPOINTMENT_ID)).thenReturn(Optional.of(appointment));
        when(offerService.replaceOffers(appointment)).thenReturn(List.of());

        service.start(APPOINTMENT_ID, RescheduleReason.NOT_EXAMINED);

        verify(appointmentService).markPendingReschedule(APPOINTMENT_ID, RescheduleReason.NOT_EXAMINED, NOW);
        verify(notificationDao).save(org.mockito.ArgumentMatchers.any(Notification.class));
    }

    @Test
    void repeatingStartAfterStatusWasRecheckedIsRejectedWithoutEffects() {
        when(appointmentService.lockById(APPOINTMENT_ID))
                .thenReturn(Optional.of(appointment(AppointmentStatus.PENDING_RESCHEDULE)));

        assertThatThrownBy(() -> service.start(APPOINTMENT_ID, RescheduleReason.DOCTOR_ABSENT))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("This appointment does not need a forced reschedule.");

        verify(appointmentService, never()).markPendingReschedule(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        verify(queueDao, never()).deleteByAppointmentId(APPOINTMENT_ID);
        verify(eventDao, never()).save(org.mockito.ArgumentMatchers.any());
        verify(notificationDao, never()).save(org.mockito.ArgumentMatchers.any());
    }

    private Appointment appointment(AppointmentStatus status) {
        return Appointment.builder().id(APPOINTMENT_ID).patientId(PATIENT_ID).doctorId(4)
                .scheduleId(8).seatNo(2).date(LocalDate.of(2026, 12, 20)).time(LocalTime.of(9, 0))
                .endTime(LocalTime.of(10, 0)).status(status).build();
    }
}
