package org.example.clinic.integration;

import org.example.clinic.entity.AppointmentStatus;
import org.example.clinic.entity.RescheduleOfferStatus;
import org.example.clinic.service.Actor;
import org.example.clinic.service.OfferAcceptanceResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Time;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("it")
@EnabledIfEnvironmentVariable(named = "CLINIC_IT_DB_URL", matches = ".+")
class TimeOffOfferConcurrencyTest extends MySqlConcurrencyTestSupport {
    @Test
    void twoPatientsAcceptingOffersForTheLastSeatProduceOneWinnerAndRefreshLoserOffers() throws Exception {
        setScheduleQuota(1);
        int firstPatient = patientIds.get(0);
        int secondPatient = patientIds.get(1);
        int firstAppointment = insertPendingAppointment(firstPatient, slotDate.plusDays(1));
        int secondAppointment = insertPendingAppointment(secondPatient, slotDate.plusDays(2));
        int firstOffer = insertOffer(firstAppointment);
        int secondOffer = insertOffer(secondAppointment);

        List<AcceptOutcome> results = runTogether(2, worker -> {
            int appointment = worker == 0 ? firstAppointment : secondAppointment;
            int offer = worker == 0 ? firstOffer : secondOffer;
            try {
                OfferAcceptanceResult result = rescheduleOfferService.accept(appointment, offer,
                        new Actor(Actor.Role.PATIENT, worker == 0 ? firstPatient : secondPatient));
                return new AcceptOutcome(result == OfferAcceptanceResult.ACCEPTED, null, appointment, offer);
            } catch (IllegalStateException exception) {
                forcedRescheduleService.refreshOffers(appointment, offer);
                return new AcceptOutcome(false, exception.getMessage(), appointment, offer);
            }
        });

        assertThat(results.stream().filter(AcceptOutcome::accepted)).hasSize(1);
        assertThat(results.stream().filter(result -> !result.accepted())).hasSize(1)
                .allSatisfy(result -> assertThat(result.message())
                        .isEqualTo("This time slot is full. Please choose another one."));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM appointments WHERE schedule_id=? AND date=? "
                        + "AND status='CONFIRMED' AND seat_no=1", Integer.class,
                scheduleId, Date.valueOf(slotDate))).isEqualTo(1);
        AcceptOutcome loser = results.stream().filter(result -> !result.accepted()).findFirst().orElseThrow();
        assertThat(jdbc.queryForObject("SELECT status FROM reschedule_offers WHERE id=?", String.class, loser.offerId()))
                .isEqualTo(RescheduleOfferStatus.EXPIRED.name());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM reschedule_offers WHERE appointment_id=? "
                        + "AND status='OFFERED' AND expires_at>?", Integer.class,
                loser.appointmentId(), Timestamp.valueOf(clinicTime.nowDateTime()))).isGreaterThan(0);
    }

    @Test
    void creatingTimeOffWhileBookingRunsLeavesNoBookedSeatOnThatDoctorDate() throws Exception {
        List<RaceOutcome> outcomes = runTogether(2, worker -> {
            if (worker == 0) {
                try {
                    List<Integer> affected = doctorTimeOffService.create(doctorId, slotDate, slotDate, "Doctor absence");
                    affected.forEach(id -> forcedRescheduleService.start(id,
                            org.example.clinic.entity.RescheduleReason.DOCTOR_ABSENT));
                    return RaceOutcome.TIME_OFF_SAVED;
                } catch (RuntimeException exception) {
                    throw exception;
                }
            }
            try {
                bookingService.book(newBooking(patientIds.get(2)), scheduleId, slotDate);
                return RaceOutcome.BOOKING_SUCCEEDED;
            } catch (IllegalStateException exception) {
                assertThat(exception.getMessage()).isEqualTo("The doctor is not available on this date.");
                return RaceOutcome.BOOKING_BLOCKED;
            }
        });

        assertThat(outcomes).contains(RaceOutcome.TIME_OFF_SAVED)
                .containsAnyOf(RaceOutcome.BOOKING_SUCCEEDED, RaceOutcome.BOOKING_BLOCKED);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM appointments WHERE schedule_id=? AND date=? "
                        + "AND status IN ('CONFIRMED','APPROVED_AWAITING_PAYMENT')", Integer.class,
                scheduleId, Date.valueOf(slotDate))).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM appointments WHERE schedule_id=? AND date=? "
                        + "AND seat_no IS NOT NULL AND status<>'CANCELLED'", Integer.class,
                scheduleId, Date.valueOf(slotDate))).isZero();
        assertThat(doctorTimeOffService.isUnavailable(doctorId, slotDate)).isTrue();
    }

    private int insertPendingAppointment(int patientId, LocalDate date) {
        jdbc.update("INSERT INTO appointments (patient_id, doctor_id, type, specialization, `date`, time, end_time, "
                        + "schedule_id, seat_no, service_id, service_name_snapshot, service_price_snapshot, status, "
                        + "reschedule_reason, reschedule_requested_at) VALUES (?,?,?,?,?,?,?,?,NULL,?,?,?,?,?,NOW())",
                patientId, doctorId, "SPECIALIST", "GENERAL", Date.valueOf(date), Time.valueOf(SLOT_START),
                Time.valueOf(SLOT_END), scheduleId, serviceId, "Concurrency test service", new BigDecimal("50.00"),
                AppointmentStatus.PENDING_RESCHEDULE.name(), "DOCTOR_ABSENT");
        int appointmentId = jdbc.queryForObject("SELECT id FROM appointments WHERE patient_id=? AND schedule_id=? "
                + "AND date=? ORDER BY id DESC LIMIT 1", Integer.class, patientId, scheduleId, Date.valueOf(date));
        jdbc.update("INSERT INTO payment_orders (order_code,patient_id,order_type,reference_id,description,total_amount,status,paid_at) "
                        + "VALUES (?,?,?,?,?,?,?,NOW())", "OFFER-IT-" + appointmentId, patientId, "APPOINTMENT",
                appointmentId, "Offer accept concurrency", new BigDecimal("50.00"), "PAID");
        return appointmentId;
    }

    private int insertOffer(int appointmentId) {
        jdbc.update("INSERT INTO reschedule_offers (appointment_id,schedule_id,offer_date,status,created_at,expires_at) "
                        + "VALUES (?,?,?,'OFFERED',?,?)", appointmentId, scheduleId, Date.valueOf(slotDate),
                Timestamp.valueOf(clinicTime.nowDateTime()), Timestamp.valueOf(clinicTime.nowDateTime().plusHours(48)));
        return jdbc.queryForObject("SELECT id FROM reschedule_offers WHERE appointment_id=? ORDER BY id DESC LIMIT 1",
                Integer.class, appointmentId);
    }

    private enum RaceOutcome { TIME_OFF_SAVED, BOOKING_SUCCEEDED, BOOKING_BLOCKED }
    private record AcceptOutcome(boolean accepted, String message, int appointmentId, int offerId) {}
}
