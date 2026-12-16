package org.example.clinic.service;

import org.example.clinic.config.ClinicTime;
import org.example.clinic.config.ForcedRescheduleJobSettings;
import org.example.clinic.dao.AppointmentEventDao;
import org.example.clinic.dao.DoctorWeekdayKey;
import org.example.clinic.dao.NotificationDao;
import org.example.clinic.dao.OverdueAppointmentCandidate;
import org.example.clinic.dao.PaymentOrderDao;
import org.example.clinic.dao.QueueDao;
import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.AppointmentStatus;
import org.example.clinic.entity.CommerceOrderType;
import org.example.clinic.entity.DayOfWeek;
import org.example.clinic.entity.PaymentOrder;
import org.example.clinic.entity.RescheduleReason;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ForcedRescheduleJobTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 14);
    private static final LocalDateTime NOW = TODAY.atTime(18, 29);

    @Mock private AppointmentService appointmentService;
    @Mock private DoctorService doctorService;
    @Mock private ForcedRescheduleService forcedRescheduleService;
    @Mock private RescheduleOfferService rescheduleOfferService;
    @Mock private AppointmentChangeService appointmentChangeService;
    @Mock private ClinicTime clinicTime;

    @BeforeEach
    void fixedClinicTime() {
        lenient().when(clinicTime.today()).thenReturn(TODAY);
        lenient().when(clinicTime.nowDateTime()).thenReturn(NOW);
    }

    @Test
    void selectsEarlierDatesAndUsesLatestScheduleEndOrAppointmentEndFallback() {
        List<OverdueAppointmentCandidate> candidates = List.of(
                candidate(1, 10, TODAY.minusDays(1), LocalTime.NOON, false),
                candidate(2, 10, TODAY, LocalTime.NOON, false),
                candidate(3, 20, TODAY, LocalTime.of(17, 45), false),
                candidate(4, 30, TODAY.minusDays(2), LocalTime.NOON, true));
        when(appointmentService.findConfirmedThroughDateWithQueueStatus(TODAY)).thenReturn(candidates);
        when(doctorService.findLatestScheduleEndsByDoctorIds(Set.of(10, 20, 30))).thenReturn(Map.of(
                new DoctorWeekdayKey(10, DayOfWeek.MONDAY), LocalTime.of(18, 0)));
        completeOtherSteps(List.of());

        ForcedRescheduleJob.JobSummary summary = job(30, 14, true).run();

        verify(doctorService, times(1)).findLatestScheduleEndsByDoctorIds(Set.of(10, 20, 30));
        verify(forcedRescheduleService).start(1, RescheduleReason.NOT_EXAMINED);
        verify(forcedRescheduleService).start(3, RescheduleReason.NOT_EXAMINED);
        verify(forcedRescheduleService, never()).start(2, RescheduleReason.NOT_EXAMINED);
        verify(forcedRescheduleService, never()).start(4, RescheduleReason.NOT_EXAMINED);
        assertThat(summary).satisfies(result -> {
            assertThat(result.candidates()).isEqualTo(4);
            assertThat(result.queueDoneSkipped()).isEqualTo(1);
            assertThat(result.overdue()).isEqualTo(2);
            assertThat(result.rescheduled()).isEqualTo(2);
        });
    }

    @Test
    void todayIsNotOverdueBeforeEndPlusGraceButIsOverdueAfterIt() {
        OverdueAppointmentCandidate candidate = candidate(5, 10, TODAY, LocalTime.NOON, false);
        when(appointmentService.findConfirmedThroughDateWithQueueStatus(TODAY)).thenReturn(List.of(candidate));
        when(doctorService.findLatestScheduleEndsByDoctorIds(Set.of(10))).thenReturn(
                Map.of(new DoctorWeekdayKey(10, DayOfWeek.MONDAY), LocalTime.of(18, 0)));
        completeOtherSteps(List.of());

        job(30, 14, true).run();
        verify(forcedRescheduleService, never()).start(5, RescheduleReason.NOT_EXAMINED);

        when(clinicTime.nowDateTime()).thenReturn(TODAY.atTime(18, 31));
        job(30, 14, true).run();
        verify(forcedRescheduleService).start(5, RescheduleReason.NOT_EXAMINED);
    }

    @Test
    void expiresOffersAndCancelsOnlyTheIdsReturnedAsUnansweredUsingClinicTimeCutoff() {
        when(appointmentService.findConfirmedThroughDateWithQueueStatus(TODAY)).thenReturn(List.of());
        when(doctorService.findLatestScheduleEndsByDoctorIds(Set.of())).thenReturn(Map.of());
        when(rescheduleOfferService.expireOffers(NOW)).thenReturn(3);
        LocalDateTime cutoff = NOW.minusDays(14);
        when(appointmentService.findPendingRescheduleRequestedBefore(cutoff)).thenReturn(List.of(41, 42));
        when(appointmentChangeService.cancelUnansweredReschedule(41, cutoff)).thenReturn(true);
        when(appointmentChangeService.cancelUnansweredReschedule(42, cutoff)).thenReturn(true);

        ForcedRescheduleJob.JobSummary summary = job(30, 14, true).run();

        verify(rescheduleOfferService).expireOffers(NOW);
        verify(appointmentService).findPendingRescheduleRequestedBefore(cutoff);
        verify(appointmentChangeService).cancelUnansweredReschedule(41, cutoff);
        verify(appointmentChangeService).cancelUnansweredReschedule(42, cutoff);
        assertThat(summary.expiredOffers()).isEqualTo(3);
        assertThat(summary.autoCancelled()).isEqualTo(2);
    }

    @Test
    void anAppointmentFailureDoesNotStopTheRestOfTheRun() {
        when(appointmentService.findConfirmedThroughDateWithQueueStatus(TODAY)).thenReturn(List.of(
                candidate(1, 10, TODAY.minusDays(1), LocalTime.NOON, false),
                candidate(2, 10, TODAY.minusDays(1), LocalTime.NOON, false)));
        when(doctorService.findLatestScheduleEndsByDoctorIds(Set.of(10))).thenReturn(Map.of());
        completeOtherSteps(List.of());
        doThrow(new IllegalStateException("simulated failure"))
                .when(forcedRescheduleService).start(1, RescheduleReason.NOT_EXAMINED);

        ForcedRescheduleJob.JobSummary summary = job(30, 14, true).run();

        verify(forcedRescheduleService).start(2, RescheduleReason.NOT_EXAMINED);
        assertThat(summary.rescheduleFailures()).isEqualTo(1);
        assertThat(summary.rescheduled()).isEqualTo(1);
    }

    @Test
    void rerunningAfterTheFirstTransitionDoesNotCreateAnotherOfferSetOrEvent() {
        Appointment appointment = Appointment.builder().id(9).patientId(70).doctorId(10)
                .date(TODAY.minusDays(1)).time(LocalTime.of(9, 0)).endTime(LocalTime.of(10, 0))
                .status(AppointmentStatus.CONFIRMED).build();
        when(appointmentService.findConfirmedThroughDateWithQueueStatus(TODAY)).thenReturn(List.of(
                candidate(9, 10, TODAY.minusDays(1), LocalTime.of(10, 0), false)));
        when(doctorService.findLatestScheduleEndsByDoctorIds(Set.of(10))).thenReturn(Map.of());
        when(appointmentService.lockById(9)).thenReturn(Optional.of(appointment));
        when(rescheduleOfferService.expireOffers(NOW)).thenReturn(0);
        when(appointmentService.findPendingRescheduleRequestedBefore(NOW.minusDays(14))).thenReturn(List.of());
        when(rescheduleOfferService.replaceOffers(appointment)).thenReturn(List.of());
        when(paymentOrderDao.findByReference(CommerceOrderType.APPOINTMENT.name(), 9)).thenReturn(Optional.empty());

        ForcedRescheduleService actualStart = new ForcedRescheduleService(paymentOrderDao, appointmentService,
                queueDao, rescheduleOfferService, eventDao, notificationDao, clinicTime);
        ForcedRescheduleJob job = new ForcedRescheduleJob(appointmentService, doctorService, actualStart,
                rescheduleOfferService, appointmentChangeService, clinicTime, new ForcedRescheduleJobSettings(30, 14, 300_000, true));

        ForcedRescheduleJob.JobSummary first = job.run();
        ForcedRescheduleJob.JobSummary second = job.run();

        assertThat(first.rescheduled()).isEqualTo(1);
        assertThat(second.rescheduled()).isZero();
        assertThat(second.rescheduleSkipped()).isEqualTo(1);
        verify(rescheduleOfferService, times(1)).replaceOffers(appointment);
        verify(eventDao, times(1)).save(any());
        verify(notificationDao, times(1)).save(any());
    }

    @Test
    void disabledPropertyPreventsScheduledRunFromTouchingServices() {
        ForcedRescheduleJob job = job(30, 14, false);

        job.scheduledRun();

        org.mockito.Mockito.verifyNoInteractions(appointmentService, doctorService, forcedRescheduleService,
                rescheduleOfferService, appointmentChangeService);
    }

    private void completeOtherSteps(List<Integer> unansweredIds) {
        LocalDateTime cutoff = NOW.minusDays(14);
        lenient().when(rescheduleOfferService.expireOffers(NOW)).thenReturn(0);
        lenient().when(appointmentService.findPendingRescheduleRequestedBefore(cutoff)).thenReturn(unansweredIds);
        unansweredIds.forEach(id -> lenient()
                .when(appointmentChangeService.cancelUnansweredReschedule(id, cutoff)).thenReturn(true));
    }

    private ForcedRescheduleJob job(int graceMinutes, int autoCancelDays, boolean enabled) {
        return new ForcedRescheduleJob(appointmentService, doctorService, forcedRescheduleService,
                rescheduleOfferService, appointmentChangeService, clinicTime,
                new ForcedRescheduleJobSettings(graceMinutes, autoCancelDays, 300_000, enabled));
    }

    private static OverdueAppointmentCandidate candidate(int id, int doctorId, LocalDate date,
                                                           LocalTime endTime, boolean queueDone) {
        return new OverdueAppointmentCandidate(id, doctorId, date, LocalTime.of(9, 0), endTime, queueDone);
    }

    @Mock private PaymentOrderDao paymentOrderDao;
    @Mock private QueueDao queueDao;
    @Mock private AppointmentEventDao eventDao;
    @Mock private NotificationDao notificationDao;
}
