package org.example.clinic.service;

import org.example.clinic.dao.AppointmentDao;
import org.example.clinic.dao.NotificationDao;
import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.AppointmentCancelledBy;
import org.example.clinic.entity.AppointmentStatus;
import org.example.clinic.observer.NotificationObserver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AppointmentServiceImplCancellationTest {
    @Mock private AppointmentDao appointmentDao;
    @Mock private NotificationDao notificationDao;

    @Test
    void cancellationPersistsMetadataClearsSeatAndKeepsPatientObserverNotification() {
        int appointmentId = 42;
        LocalDateTime cancelledAt = LocalDateTime.of(2026, 12, 14, 10, 15);
        Appointment appointment = Appointment.builder().id(appointmentId).patientId(8)
                .date(LocalDate.of(2026, 12, 15)).time(LocalTime.NOON)
                .seatNo(2).status(AppointmentStatus.CONFIRMED).build();
        when(appointmentDao.lockById(appointmentId)).thenReturn(Optional.of(appointment));
        AppointmentServiceImpl service = new AppointmentServiceImpl(appointmentDao,
                List.of(new NotificationObserver(notificationDao)));

        service.cancel(appointmentId, cancelledAt, AppointmentCancelledBy.PATIENT, "changed plans");

        verify(appointmentDao).updateCancellation(appointmentId, cancelledAt,
                AppointmentCancelledBy.PATIENT, "changed plans");
        ArgumentCaptor<org.example.clinic.entity.Notification> notification =
                ArgumentCaptor.forClass(org.example.clinic.entity.Notification.class);
        verify(notificationDao).save(notification.capture());
        assertThat(notification.getValue().getUserId()).isEqualTo(8);
        assertThat(notification.getValue().getMessage()).contains("has been cancelled");
        assertThat(appointment.getStatus()).isEqualTo(AppointmentStatus.CANCELLED);
        assertThat(appointment.getSeatNo()).isNull();
        assertThat(appointment.getCancelledAt()).isEqualTo(cancelledAt);
        assertThat(appointment.getCancelledBy()).isEqualTo(AppointmentCancelledBy.PATIENT);
        assertThat(appointment.getCancelReason()).isEqualTo("changed plans");
    }
}
