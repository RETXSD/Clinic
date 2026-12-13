package org.example.clinic.integration;

import org.example.clinic.entity.AppointmentStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("it")
@EnabledIfEnvironmentVariable(named = "CLINIC_IT_DB_URL", matches = ".+")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class QueueConcurrencyTest extends MySqlConcurrencyTestSupport {

    @Test
    void fifteenConfirmedAppointmentsForOneDoctorReceiveSequentialUniqueQueueNumbers() throws Exception {
        List<Integer> appointmentIds = new ArrayList<>();
        for (int index = 0; index < 15; index++) {
            appointmentIds.add(insertConfirmedAppointment(patientIds.get(index), index + 1));
        }

        List<Integer> assignedNumbers = runTogether(15, worker -> queueService
                .createQueueEntry(appointmentIds.get(worker), doctorId, slotDate)
                .getQueueNumber());

        assertThat(assignedNumbers).containsExactlyInAnyOrderElementsOf(
                IntStream.rangeClosed(1, 15).boxed().toList());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM queue WHERE doctor_id=? AND queue_date=?",
                Long.class, doctorId, java.sql.Date.valueOf(slotDate))).isEqualTo(15L);
        assertThat(jdbc.queryForObject("SELECT COUNT(DISTINCT queue_number) FROM queue "
                        + "WHERE doctor_id=? AND queue_date=?", Long.class,
                doctorId, java.sql.Date.valueOf(slotDate))).isEqualTo(15L);
        assertThat(jdbc.queryForList("SELECT status FROM appointments WHERE id IN (" +
                        String.join(",", appointmentIds.stream().map(id -> "?").toList()) + ")",
                String.class, appointmentIds.toArray())).containsOnly(AppointmentStatus.CONFIRMED.name());
    }
}
