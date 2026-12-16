package org.example.clinic.integration;

import org.example.clinic.service.ForcedRescheduleJob;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Time;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("it")
@EnabledIfEnvironmentVariable(named = "CLINIC_IT_DB_URL", matches = ".+")
class ForcedRescheduleJobConcurrencyTest extends MySqlConcurrencyTestSupport {
    @Test
    void parallelJobRunsCreateOnlyOneTransitionEventAndOfferSetPerAppointment() throws Exception {
        int first = insertOverdueConfirmedAppointment(patientIds.get(0));
        int second = insertOverdueConfirmedAppointment(patientIds.get(1));

        runTogether(2, ignored -> forcedRescheduleJob.run());

        for (int appointmentId : List.of(first, second)) {
            assertThat(jdbc.queryForObject("SELECT status FROM appointments WHERE id=?", String.class,
                    appointmentId)).isEqualTo("PENDING_RESCHEDULE");
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM appointment_events "
                            + "WHERE appointment_id=? AND event_type='RESCHEDULE_OFFERED'", Integer.class,
                    appointmentId)).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM reschedule_offers "
                            + "WHERE appointment_id=? AND status='OFFERED'", Integer.class,
                    appointmentId)).isEqualTo(2);
        }
    }

    @org.springframework.beans.factory.annotation.Autowired
    private ForcedRescheduleJob forcedRescheduleJob;

    private int insertOverdueConfirmedAppointment(int patientId) {
        LocalDate yesterday = clinicTime.today().minusDays(1);
        jdbc.update("INSERT INTO appointments (patient_id,doctor_id,type,specialization,`date`,time,end_time,"
                        + "schedule_id,seat_no,service_id,service_name_snapshot,service_price_snapshot,status) "
                        + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)",
                patientId, doctorId, "SPECIALIST", "GENERAL", Date.valueOf(yesterday),
                Time.valueOf(SLOT_START), Time.valueOf(SLOT_END), scheduleId, 1, serviceId,
                "Concurrency test service", new BigDecimal("50.00"), "CONFIRMED");
        int appointmentId = jdbc.queryForObject("SELECT id FROM appointments WHERE patient_id=? AND date=? "
                        + "ORDER BY id DESC LIMIT 1", Integer.class, patientId, Date.valueOf(yesterday));
        jdbc.update("INSERT INTO payment_orders (order_code,patient_id,order_type,reference_id,description,"
                        + "total_amount,status,paid_at) VALUES (?,?,?,?,?,?,?,NOW())",
                "JOB-IT-" + appointmentId, patientId, "APPOINTMENT", appointmentId,
                "Forced-reschedule job concurrency", new BigDecimal("50.00"), "PAID");
        return appointmentId;
    }
}
