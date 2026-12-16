package org.example.clinic.integration;

import org.example.clinic.entity.Appointment;
import org.example.clinic.service.Actor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("it")
@EnabledIfEnvironmentVariable(named = "CLINIC_IT_DB_URL", matches = ".+")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class CancellationConcurrencyTest extends MySqlConcurrencyTestSupport {

    @Test
    void tenConcurrentCancelsOfPaidAppointmentCreateOneRefundAndOneCancellationEvent() throws Exception {
        Appointment appointment = paidAppointment(patientIds.getFirst());

        List<CancelOutcome> outcomes = runTogether(10, ignored -> {
            try {
                appointmentChangeService.cancel(appointment.getId(),
                        new Actor(Actor.Role.SYSTEM, null), "Concurrency test cancellation");
                return new CancelOutcome(true, null);
            } catch (IllegalStateException exception) {
                return new CancelOutcome(false, exception.getMessage());
            }
        });

        assertThat(outcomes.stream().filter(CancelOutcome::success)).hasSize(1);
        assertThat(outcomes.stream().filter(outcome -> !outcome.success())).hasSize(9)
                .allSatisfy(outcome -> assertThat(outcome.message())
                        .isEqualTo("This appointment can no longer be cancelled."));
        assertThat(jdbc.queryForObject("SELECT refund_status FROM payment_orders WHERE reference_id=?",
                String.class, appointment.getId())).isEqualTo("REQUESTED");
        assertThat(countEvents(appointment.getId(), "REFUND_REQUESTED")).isEqualTo(1);
        assertThat(countEvents(appointment.getId(), "CANCELLED")).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT status FROM appointments WHERE id=?", String.class, appointment.getId()))
                .isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM queue WHERE appointment_id=?", Integer.class,
                appointment.getId())).isZero();
    }

    @Test
    void concurrentCancellationAndBookingNeverShareAnActiveSeat() throws Exception {
        setScheduleQuota(1);
        Appointment appointment = newBooking(patientIds.get(0));
        bookingService.book(appointment, scheduleId, slotDate);

        List<RaceOutcome> outcomes = runTogether(2, worker -> {
            if (worker == 0) {
                appointmentChangeService.cancel(appointment.getId(),
                        new Actor(Actor.Role.SYSTEM, null), "Seat release test");
                return new RaceOutcome(true, null);
            }
            try {
                bookingService.book(newBooking(patientIds.get(1)), scheduleId, slotDate);
                return new RaceOutcome(true, null);
            } catch (IllegalStateException exception) {
                return new RaceOutcome(false, exception.getMessage());
            }
        });

        assertThat(outcomes.getFirst().success()).isTrue();
        assertThat(countActiveAppointments()).isLessThanOrEqualTo(1);
        assertThat(activeSeatNumbers()).doesNotHaveDuplicates().allSatisfy(seat -> assertThat(seat).isBetween(1, 1));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM appointments WHERE schedule_id=? AND date=? "
                        + "AND status <> 'CANCELLED' AND seat_no IS NULL", Integer.class,
                scheduleId, java.sql.Date.valueOf(slotDate))).isZero();
    }

    private Appointment paidAppointment(int patientId) throws Exception {
        Appointment appointment = newBooking(patientId);
        bookingService.book(appointment, scheduleId, slotDate);
        jdbc.update("UPDATE appointments SET status='CONFIRMED' WHERE id=?", appointment.getId());
        jdbc.update("INSERT INTO payment_orders (order_code, patient_id, order_type, reference_id, description, "
                        + "total_amount, status, paid_at) VALUES (?,?,?,?,?,?,?,NOW())",
                "CANCEL-IT-" + appointment.getId(), patientId, "APPOINTMENT", appointment.getId(),
                "Concurrency appointment", new BigDecimal("50.00"), "PAID");
        jdbc.update("INSERT INTO queue (appointment_id, doctor_id, queue_date, queue_number, status) VALUES (?,?,?,?,?)",
                appointment.getId(), doctorId, slotDate, 1, "WAITING");
        return appointment;
    }

    private int countEvents(int appointmentId, String type) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM appointment_events WHERE appointment_id=? AND event_type=?",
                Integer.class, appointmentId, type);
    }

    private record CancelOutcome(boolean success, String message) {}
    private record RaceOutcome(boolean success, String message) {}
}
