package org.example.clinic.service;

import org.example.clinic.config.ClinicTime;
import org.example.clinic.config.ForcedRescheduleJobSettings;
import org.example.clinic.dao.DoctorWeekdayKey;
import org.example.clinic.dao.OverdueAppointmentCandidate;
import org.example.clinic.entity.DayOfWeek;
import org.example.clinic.entity.RescheduleReason;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Component
public class ForcedRescheduleJob {
    private static final Logger log = LoggerFactory.getLogger(ForcedRescheduleJob.class);
    private static final String ALREADY_HANDLED = "This appointment does not need a forced reschedule.";

    private final AppointmentService appointmentService;
    private final DoctorService doctorService;
    private final ForcedRescheduleService forcedRescheduleService;
    private final RescheduleOfferService rescheduleOfferService;
    private final AppointmentChangeService appointmentChangeService;
    private final ClinicTime clinicTime;
    private final ForcedRescheduleJobSettings settings;

    public ForcedRescheduleJob(AppointmentService appointmentService, DoctorService doctorService,
                               ForcedRescheduleService forcedRescheduleService,
                               RescheduleOfferService rescheduleOfferService,
                               AppointmentChangeService appointmentChangeService, ClinicTime clinicTime,
                               ForcedRescheduleJobSettings settings) {
        this.appointmentService = appointmentService;
        this.doctorService = doctorService;
        this.forcedRescheduleService = forcedRescheduleService;
        this.rescheduleOfferService = rescheduleOfferService;
        this.appointmentChangeService = appointmentChangeService;
        this.clinicTime = clinicTime;
        this.settings = settings;
    }

    @Scheduled(fixedDelayString = "${clinic.reschedule.scan-interval-ms:300000}", initialDelay = 60000)
    public void scheduledRun() {
        if (settings.enabled()) run();
    }

    public JobSummary run() {

        var today = clinicTime.today();
        LocalDateTime now = clinicTime.nowDateTime();
        List<OverdueAppointmentCandidate> candidates = appointmentService
                .findConfirmedThroughDateWithQueueStatus(today);
        Set<Integer> doctorIds = candidates.stream().map(OverdueAppointmentCandidate::doctorId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<DoctorWeekdayKey, LocalTime> latestScheduleEnds = doctorService
                .findLatestScheduleEndsByDoctorIds(doctorIds);

        int queueDoneSkipped = 0;
        int overdue = 0;
        int rescheduled = 0;
        int rescheduleSkipped = 0;
        int rescheduleFailures = 0;
        for (OverdueAppointmentCandidate candidate : candidates) {
            if (candidate.queueDone()) {
                queueDoneSkipped++;
                continue;
            }
            if (!isOverdue(candidate, today, now, latestScheduleEnds)) continue;
            overdue++;
            try {
                forcedRescheduleService.start(candidate.appointmentId(), RescheduleReason.NOT_EXAMINED);
                rescheduled++;
            } catch (IllegalStateException exception) {
                if (ALREADY_HANDLED.equals(exception.getMessage())) {
                    rescheduleSkipped++;
                } else {
                    rescheduleFailures++;
                    log.error("Could not start end-of-day rescheduling.", exception);
                }
            } catch (Exception exception) {
                rescheduleFailures++;
                log.error("Could not start end-of-day rescheduling.", exception);
            }
        }

        int expiredOffers = rescheduleOfferService.expireOffers(now);
        LocalDateTime requestedBefore = now.minusDays(settings.autoCancelDays());
        List<Integer> unanswered = appointmentService.findPendingRescheduleRequestedBefore(requestedBefore);
        int autoCancelled = 0;
        int autoCancelSkipped = 0;
        int autoCancelFailures = 0;
        for (Integer appointmentId : unanswered) {
            try {
                if (appointmentChangeService.cancelUnansweredReschedule(appointmentId, requestedBefore)) {
                    autoCancelled++;
                } else {
                    autoCancelSkipped++;
                }
            } catch (Exception exception) {
                autoCancelFailures++;
                log.error("Could not automatically cancel an unanswered reschedule.", exception);
            }
        }

        JobSummary summary = new JobSummary(candidates.size(), queueDoneSkipped, overdue, rescheduled,
                rescheduleSkipped, rescheduleFailures, expiredOffers, unanswered.size(), autoCancelled,
                autoCancelSkipped, autoCancelFailures);
        log.info("Forced-reschedule job: candidates={}, queueDoneSkipped={}, overdue={}, rescheduled={}, "
                        + "rescheduleSkipped={}, rescheduleFailures={}, offersExpired={}, autoCancelCandidates={}, "
                        + "autoCancelled={}, autoCancelSkipped={}, autoCancelFailures={}",
                summary.candidates(), summary.queueDoneSkipped(), summary.overdue(), summary.rescheduled(),
                summary.rescheduleSkipped(), summary.rescheduleFailures(), summary.expiredOffers(),
                summary.autoCancelCandidates(), summary.autoCancelled(), summary.autoCancelSkipped(),
                summary.autoCancelFailures());
        return summary;
    }

    private boolean isOverdue(OverdueAppointmentCandidate appointment, java.time.LocalDate today,
                              LocalDateTime now, Map<DoctorWeekdayKey, LocalTime> latestScheduleEnds) {
        if (appointment.date().isBefore(today)) return true;
        if (!appointment.date().equals(today)) return false;

        LocalTime dayEnd = null;
        if (appointment.doctorId() != null) {
            DayOfWeek weekday = DayOfWeek.valueOf(appointment.date().getDayOfWeek().name());
            dayEnd = latestScheduleEnds.get(new DoctorWeekdayKey(appointment.doctorId(), weekday));
        }
        if (dayEnd == null) dayEnd = appointment.endTime();
        if (dayEnd == null) {
            log.warn("Cannot calculate the end of day for a confirmed appointment without an end time.");
            return false;
        }
        LocalDateTime deadline = appointment.date().atTime(dayEnd).plusMinutes(settings.graceMinutes());
        return !now.isBefore(deadline);
    }

    public record JobSummary(int candidates, int queueDoneSkipped, int overdue, int rescheduled,
                             int rescheduleSkipped, int rescheduleFailures,
                             int expiredOffers, int autoCancelCandidates, int autoCancelled,
                             int autoCancelSkipped, int autoCancelFailures) {}
}
