package org.example.clinic.integration;

import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.AppointmentStatus;
import org.example.clinic.service.Actor;
import org.example.clinic.service.AppointmentChangeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Time;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("it")
@EnabledIfEnvironmentVariable(named = "CLINIC_IT_DB_URL", matches = ".+")
class AppointmentRescheduleConcurrencyTest extends MySqlConcurrencyTestSupport {
    private static final LocalTime[][] SOURCE_RANGES = {
            {LocalTime.of(8, 0), LocalTime.of(9, 0)},
            {LocalTime.NOON, LocalTime.of(13, 0)},
            {LocalTime.of(14, 0), LocalTime.of(15, 0)},
            {LocalTime.of(15, 0), LocalTime.of(16, 0)},
            {LocalTime.of(16, 0), LocalTime.of(17, 0)},
            {LocalTime.of(18, 0), LocalTime.of(19, 0)}
    };
    private static final LocalTime TARGET_START = LocalTime.of(19, 0);
    private static final LocalTime TARGET_END = LocalTime.of(20, 0);

    @BeforeEach
    void removeExtraSchedules() {
        jdbc.update("DELETE FROM doctor_schedules WHERE id<>?", scheduleId);
    }

    @Test
    void sixAppointmentsMovingToOneRemainingSeatProduceOneWinnerAndKeepLosersUntouched() throws Exception {
        int targetScheduleId = insertTargetSchedule(1);
        List<Integer> sourceScheduleIds = insertSourceSchedules(6);
        List<Integer> appointmentIds = new ArrayList<>();
        for (int index = 0; index < 6; index++) {
            appointmentIds.add(insertPaidConfirmedAppointment(patientIds.get(index), sourceScheduleIds.get(index), index + 1));
        }

        List<MoveOutcome> results = runTogether(6, index -> attemptMove(
                appointmentIds.get(index), patientIds.get(index), targetScheduleId));

        assertThat(results.stream().filter(MoveOutcome::success)).hasSize(1);
        assertThat(results.stream().filter(outcome -> !outcome.success())).hasSize(5)
                .allSatisfy(outcome -> assertThat(outcome.message())
                        .isEqualTo("This time slot is full. Please choose another one."));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM appointments WHERE schedule_id=? AND date=? "
                        + "AND status<>'CANCELLED'", Integer.class, targetScheduleId, Date.valueOf(slotDate))).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM appointments WHERE schedule_id<>? AND date=? "
                        + "AND status='CONFIRMED' AND seat_no=1", Integer.class,
                targetScheduleId, Date.valueOf(slotDate))).isEqualTo(5);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM queue q JOIN appointments a ON a.id=q.appointment_id "
                        + "WHERE a.schedule_id<>? AND a.status='CONFIRMED'", Integer.class, targetScheduleId)).isEqualTo(5);
    }

    @Test
    void rescheduleRacingWithNewBookingForLastSeatHasOneWinner() throws Exception {
        int targetScheduleId = insertTargetSchedule(1);
        int sourceScheduleId = insertSourceSchedules(1).getFirst();
        int appointmentId = insertPaidConfirmedAppointment(patientIds.getFirst(), sourceScheduleId, 1);

        List<MoveOutcome> results = runTogether(2, worker -> {
            if (worker == 0) return attemptMove(appointmentId, patientIds.getFirst(), targetScheduleId);
            try {
                bookingService.book(newBooking(patientIds.get(1)), targetScheduleId, slotDate);
                return new MoveOutcome(true, null);
            } catch (IllegalStateException exception) {
                return new MoveOutcome(false, exception.getMessage());
            }
        });

        assertThat(results.stream().filter(MoveOutcome::success)).hasSize(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM appointments WHERE schedule_id=? AND date=? "
                        + "AND status<>'CANCELLED'", Integer.class, targetScheduleId, Date.valueOf(slotDate))).isEqualTo(1);
        assertThat(jdbc.queryForList("SELECT seat_no FROM appointments WHERE schedule_id=? AND date=? "
                        + "AND status<>'CANCELLED'", Integer.class, targetScheduleId, Date.valueOf(slotDate)))
                .containsExactly(1).doesNotHaveDuplicates();
    }

    @Test
    void twoMovesToOneDoctorAndDateReceiveDistinctQueueNumbers() throws Exception {
        int targetScheduleId = insertTargetSchedule(2);
        List<Integer> sourceScheduleIds = insertSourceSchedules(2);
        int firstId = insertPaidConfirmedAppointment(patientIds.get(0), sourceScheduleIds.get(0), 1);
        int secondId = insertPaidConfirmedAppointment(patientIds.get(1), sourceScheduleIds.get(1), 2);

        List<MoveOutcome> results = runTogether(2, worker -> attemptMove(
                worker == 0 ? firstId : secondId, patientIds.get(worker), targetScheduleId));

        assertThat(results).allSatisfy(result -> assertThat(result.success()).isTrue());
        List<Integer> numbers = jdbc.queryForList("SELECT q.queue_number FROM queue q JOIN appointments a "
                        + "ON a.id=q.appointment_id WHERE a.schedule_id=? AND a.date=? ORDER BY q.queue_number",
                Integer.class, targetScheduleId, Date.valueOf(slotDate));
        assertThat(numbers).hasSize(2).doesNotHaveDuplicates();
    }

    private int insertTargetSchedule(int quota) {
        jdbc.update("INSERT INTO doctor_schedules (doctor_id, day_of_week, start_time, end_time, quota) VALUES (?,?,?,?,?)",
                doctorId, slotDate.getDayOfWeek().name(), Time.valueOf(TARGET_START), Time.valueOf(TARGET_END), quota);
        return jdbc.queryForObject("SELECT id FROM doctor_schedules WHERE doctor_id=? AND start_time=? ORDER BY id DESC LIMIT 1",
                Integer.class, doctorId, Time.valueOf(TARGET_START));
    }

    private List<Integer> insertSourceSchedules(int count) {
        List<Integer> ids = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            if (index == 0) {
                ids.add(scheduleId);
            } else {
                LocalTime start = SOURCE_RANGES[index][0];
                LocalTime end = SOURCE_RANGES[index][1];
                jdbc.update("INSERT INTO doctor_schedules (doctor_id, day_of_week, start_time, end_time, quota) "
                                + "VALUES (?,?,?,?,?)", doctorId, slotDate.getDayOfWeek().name(),
                        Time.valueOf(start), Time.valueOf(end), 1);
                ids.add(jdbc.queryForObject("SELECT id FROM doctor_schedules WHERE doctor_id=? AND start_time=? "
                                + "ORDER BY id DESC LIMIT 1", Integer.class, doctorId, Time.valueOf(start)));
            }
        }
        return ids;
    }

    private int insertPaidConfirmedAppointment(int patientId, int sourceScheduleId, int queueNumber) {
        int index = queueNumber - 1;
        LocalTime start = index == 0 ? SLOT_START : SOURCE_RANGES[index][0];
        LocalTime end = index == 0 ? SLOT_END : SOURCE_RANGES[index][1];
        jdbc.update("INSERT INTO appointments (patient_id, doctor_id, type, specialization, `date`, time, end_time, "
                        + "schedule_id, seat_no, service_id, service_name_snapshot, service_price_snapshot, status) "
                        + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)", patientId, doctorId, "SPECIALIST", "GENERAL",
                Date.valueOf(slotDate), Time.valueOf(start), Time.valueOf(end), sourceScheduleId, 1, serviceId,
                "Concurrency test service", new BigDecimal("50.00"), AppointmentStatus.CONFIRMED.name());
        int appointmentId = jdbc.queryForObject("SELECT id FROM appointments WHERE patient_id=? AND schedule_id=? "
                + "AND date=? ORDER BY id DESC LIMIT 1", Integer.class, patientId, sourceScheduleId, Date.valueOf(slotDate));
        jdbc.update("INSERT INTO payment_orders (order_code, patient_id, order_type, reference_id, description, "
                        + "total_amount, status, paid_at) VALUES (?,?,?,?,?,?,?,NOW())",
                "RESCHEDULE-IT-" + appointmentId, patientId, "APPOINTMENT", appointmentId,
                "Reschedule concurrency", new BigDecimal("50.00"), "PAID");
        jdbc.update("INSERT INTO queue (appointment_id, doctor_id, queue_date, queue_number, status) VALUES (?,?,?,?,?)",
                appointmentId, doctorId, slotDate, queueNumber, "WAITING");
        return appointmentId;
    }

    private MoveOutcome attemptMove(int appointmentId, int patientId, int newScheduleId) {
        try {
            appointmentChangeService.move(appointmentId, newScheduleId, slotDate,
                    new Actor(Actor.Role.PATIENT, patientId), AppointmentChangeService.Kind.VOLUNTARY);
            return new MoveOutcome(true, null);
        } catch (IllegalStateException exception) {
            return new MoveOutcome(false, exception.getMessage());
        }
    }

    private record MoveOutcome(boolean success, String message) {}
}
