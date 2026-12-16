package org.example.clinic.integration;

import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.AppointmentStatus;
import org.example.clinic.service.Actor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.sql.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("it")
@EnabledIfEnvironmentVariable(named = "CLINIC_IT_DB_URL", matches = ".+")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class BookingConcurrencyTest extends MySqlConcurrencyTestSupport {

    @Test
    void twentyPatientsRacingForQuotaThreeProduceExactlyThreeUniqueSeats() throws Exception {
        setScheduleQuota(3);

        List<BookingOutcome> outcomes = runTogether(20,
                worker -> attemptBooking(patientIds.get(worker)));

        List<BookingOutcome> successes = outcomes.stream().filter(BookingOutcome::success).toList();
        List<BookingOutcome> failures = outcomes.stream().filter(outcome -> !outcome.success()).toList();
        assertThat(successes).hasSize(3);
        assertThat(failures).hasSize(17)
                .allSatisfy(outcome -> assertThat(outcome.message())
                        .isEqualTo("This time slot is full. Please choose another one."));
        assertThat(countActiveAppointments()).isEqualTo(3);
        assertThat(activeSeatNumbers()).containsExactly(1, 2, 3).doesNotHaveDuplicates();
    }

    @Test
    void samePatientRacingFiveTimesGetsOnlyOneActiveBooking() throws Exception {
        List<BookingOutcome> outcomes = runTogether(5,
                ignored -> attemptBooking(patientIds.getFirst()));

        assertThat(outcomes.stream().filter(BookingOutcome::success)).hasSize(1);
        assertThat(outcomes.stream().filter(outcome -> !outcome.success())).hasSize(4);
        assertThat(countActiveAppointments()).isEqualTo(1);
        assertThat(activeSeatNumbers()).hasSize(1).doesNotHaveDuplicates();
    }

    @Test
    void cancellationFreesSeatForAnotherBookingAndLeavesActiveSeatsUnique() throws Exception {
        Appointment first = newBooking(patientIds.get(0));
        bookingService.book(first, scheduleId, slotDate);
        Appointment second = newBooking(patientIds.get(1));
        bookingService.book(second, scheduleId, slotDate);
        assertThat(first.getSeatNo()).isEqualTo(1);
        assertThat(second.getSeatNo()).isEqualTo(2);

        appointmentChangeService.cancel(first.getId(), new Actor(Actor.Role.SYSTEM, null), "Test seat release");
        assertThat(jdbc.queryForObject("SELECT seat_no FROM appointments WHERE id=?", Integer.class, first.getId()))
                .isNull();

        Appointment replacement = newBooking(patientIds.get(0));
        bookingService.book(replacement, scheduleId, slotDate);

        assertThat(replacement.getSeatNo()).isEqualTo(1);
        assertThat(countActiveAppointments()).isEqualTo(2);
        assertThat(activeSeatNumbers()).containsExactly(1, 2).doesNotHaveDuplicates();
        assertThat(jdbc.queryForObject("SELECT status FROM appointments WHERE id=?", String.class, first.getId()))
                .isEqualTo(AppointmentStatus.CANCELLED.name());
    }

    @Test
    void uniqueKeysIndependentlyRejectDuplicateSeatsPatientsAndQueueNumbers() throws Exception {
        insertAppointmentWithJdbc(patientIds.get(0), 1, AppointmentStatus.CONFIRMED);
        assertDuplicateKey(() -> insertAppointmentWithJdbc(patientIds.get(1), 1, AppointmentStatus.CONFIRMED));

        insertAppointmentWithJdbc(patientIds.get(2), 2, AppointmentStatus.CONFIRMED);
        assertDuplicateKey(() -> insertAppointmentWithJdbc(patientIds.get(2), 3, AppointmentStatus.CONFIRMED));

        int firstAppointmentId = insertConfirmedAppointment(patientIds.get(3), 4);
        int secondAppointmentId = insertConfirmedAppointment(patientIds.get(4), 5);
        insertQueueRow(firstAppointmentId, 1);
        assertDuplicateKey(() -> insertQueueRow(secondAppointmentId, 1));
    }

    private BookingOutcome attemptBooking(int patientId) {
        try {
            bookingService.book(newBooking(patientId), scheduleId, slotDate);
            return new BookingOutcome(true, null);
        } catch (IllegalStateException exception) {
            return new BookingOutcome(false, exception.getMessage());
        }
    }

    private void insertQueueRow(int appointmentId, int queueNumber) throws Exception {
        String sql = "INSERT INTO queue (appointment_id, doctor_id, queue_date, queue_number, status) "
                + "VALUES (?,?,?,?,?)";
        try (var connection = dataSource.getConnection(); var statement = connection.prepareStatement(sql)) {
            statement.setInt(1, appointmentId);
            statement.setInt(2, doctorId);
            statement.setDate(3, Date.valueOf(slotDate));
            statement.setInt(4, queueNumber);
            statement.setString(5, "WAITING");
            statement.executeUpdate();
        }
    }

    private void assertDuplicateKey(ThrowingSqlRunnable insert) throws Exception {
        java.sql.SQLException exception = org.junit.jupiter.api.Assertions.assertThrows(
                java.sql.SQLException.class, insert::run);
        assertThat(exception.getErrorCode()).isEqualTo(1062);
        assertThat(exception.getSQLState()).isEqualTo("23000");
    }

    @FunctionalInterface
    private interface ThrowingSqlRunnable {
        void run() throws Exception;
    }

    private record BookingOutcome(boolean success, String message) {}
}
