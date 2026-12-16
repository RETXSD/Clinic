package org.example.clinic.service;

import org.example.clinic.config.AppointmentCancellationSettings;
import org.example.clinic.config.AppointmentRescheduleSettings;
import org.example.clinic.config.ClinicTime;
import org.example.clinic.dao.AppointmentEventDao;
import org.example.clinic.dao.NotificationDao;
import org.example.clinic.dao.PaymentOrderDao;
import org.example.clinic.dao.QueueDao;
import org.example.clinic.entity.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringJUnitConfig(AppointmentMoveTransactionTest.Config.class)
class AppointmentMoveTransactionTest {
    private static final int APPOINTMENT_ID = 42;
    private static final int PATIENT_ID = 9;
    private static final int ORDER_ID = 31;
    private static final int SCHEDULE_ID = 7;
    private static final int DOCTOR_ID = 14;
    private static final LocalDate TARGET_DATE = LocalDate.of(2026, 12, 15);

    @Autowired private AppointmentChangeService service;
    @Autowired private PaymentOrderDao paymentOrderDao;
    @Autowired private AppointmentService appointmentService;
    @Autowired private QueueDao queueDao;
    @Autowired private QueueService queueService;
    @Autowired private SlotReservationService slotReservationService;
    @Autowired private AppointmentEventDao eventDao;
    @Autowired private NotificationDao notificationDao;
    @Autowired private ClinicTime clinicTime;
    @Autowired private RecordingTransactionManager transactionManager;

    @BeforeEach
    void fixClinicTime() {
        lenient().when(clinicTime.nowDateTime()).thenReturn(LocalDateTime.of(2026, 12, 14, 9, 0));
    }

    @Test
    void queueFailureRollsBackAppointmentMoveAndLeavesNoEventsOrNotifications() {
        PaymentOrder order = PaymentOrder.builder().id(ORDER_ID).patientId(PATIENT_ID)
                .orderType(CommerceOrderType.APPOINTMENT).referenceId(APPOINTMENT_ID)
                .status(CommerceOrderStatus.PAID).build();
        Appointment appointment = Appointment.builder().id(APPOINTMENT_ID).patientId(PATIENT_ID)
                .doctorId(3).scheduleId(6).date(TARGET_DATE.plusDays(1)).time(LocalTime.NOON)
                .endTime(LocalTime.of(13, 0)).seatNo(1).rescheduleCount(0)
                .status(AppointmentStatus.CONFIRMED).specialization(Specialization.GENERAL).build();
        DoctorSchedule schedule = DoctorSchedule.builder().id(SCHEDULE_ID).doctorId(DOCTOR_ID)
                .startTime(LocalTime.of(10, 0)).endTime(LocalTime.of(11, 0)).build();
        Doctor doctor = Doctor.builder().id(DOCTOR_ID).name("Dr Target").build();

        when(paymentOrderDao.findByReference("APPOINTMENT", APPOINTMENT_ID)).thenReturn(Optional.of(order));
        when(paymentOrderDao.lockById(ORDER_ID)).thenReturn(Optional.of(order));
        when(appointmentService.lockById(APPOINTMENT_ID)).thenReturn(Optional.of(appointment));
        when(slotReservationService.reserve(PATIENT_ID, Specialization.GENERAL, SCHEDULE_ID,
                TARGET_DATE, APPOINTMENT_ID, false))
                .thenReturn(new SlotReservationService.Reservation(schedule, doctor, 2));
        doThrow(new IllegalStateException("queue insert failed"))
                .when(queueService).createQueueEntry(APPOINTMENT_ID, DOCTOR_ID, TARGET_DATE);

        assertThatThrownBy(() -> service.move(APPOINTMENT_ID, SCHEDULE_ID, TARGET_DATE,
                new Actor(Actor.Role.PATIENT, PATIENT_ID), AppointmentChangeService.Kind.VOLUNTARY))
                .isInstanceOf(IllegalStateException.class).hasMessage("queue insert failed");

        verify(appointmentService).reschedule(APPOINTMENT_ID, DOCTOR_ID, SCHEDULE_ID, TARGET_DATE,
                LocalTime.of(10, 0), LocalTime.of(11, 0), 2, AppointmentStatus.CONFIRMED, true);
        verify(queueDao).deleteByAppointmentId(APPOINTMENT_ID);
        org.mockito.Mockito.verifyNoInteractions(eventDao, notificationDao);
        assertThat(transactionManager.rollbackCount()).isEqualTo(1);
        assertThat(transactionManager.commitCount()).isZero();
    }

    @Configuration
    @EnableTransactionManagement
    static class Config {
        @Bean PaymentOrderDao paymentOrderDao() { return mock(PaymentOrderDao.class); }
        @Bean AppointmentService appointmentService() { return mock(AppointmentService.class); }
        @Bean QueueDao queueDao() { return mock(QueueDao.class); }
        @Bean QueueService queueService() { return mock(QueueService.class); }
        @Bean SlotReservationService slotReservationService() { return mock(SlotReservationService.class); }
        @Bean AppointmentEventDao eventDao() { return mock(AppointmentEventDao.class); }
        @Bean NotificationDao notificationDao() { return mock(NotificationDao.class); }
        @Bean ClinicTime clinicTime() { return mock(ClinicTime.class); }
        @Bean AppointmentCancellationSettings cancellationSettings() { return new AppointmentCancellationSettings(2); }
        @Bean AppointmentRescheduleSettings rescheduleSettings() { return new AppointmentRescheduleSettings(2, 2); }
        @Bean AppointmentChangeService appointmentChangeService(PaymentOrderDao paymentOrderDao,
                AppointmentService appointmentService, QueueDao queueDao, QueueService queueService,
                SlotReservationService slotReservationService, AppointmentEventDao eventDao,
                NotificationDao notificationDao, ClinicTime clinicTime,
                AppointmentCancellationSettings cancellationSettings,
                AppointmentRescheduleSettings rescheduleSettings) {
            return new AppointmentChangeService(paymentOrderDao, appointmentService, queueDao, queueService,
                    slotReservationService, eventDao, notificationDao, clinicTime, cancellationSettings,
                    rescheduleSettings);
        }
        @Bean RecordingTransactionManager transactionManager() { return new RecordingTransactionManager(); }
    }

    static class RecordingTransactionManager implements PlatformTransactionManager {
        private final AtomicInteger commits = new AtomicInteger();
        private final AtomicInteger rollbacks = new AtomicInteger();

        @Override public TransactionStatus getTransaction(TransactionDefinition definition) {
            return new SimpleTransactionStatus();
        }
        @Override public void commit(TransactionStatus status) { commits.incrementAndGet(); }
        @Override public void rollback(TransactionStatus status) { rollbacks.incrementAndGet(); }
        int commitCount() { return commits.get(); }
        int rollbackCount() { return rollbacks.get(); }
    }
}
