package org.example.clinic.dao;

import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.AppointmentStatus;
import org.example.clinic.entity.AppointmentCancelledBy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDateTime;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class AppointmentDaoImplTest {
    private static final Integer APPOINTMENT_ID = 44;

    @Mock
    private JdbcTemplate jdbc;

    private AppointmentDaoImpl appointmentDao;

    @BeforeEach
    void setUp() {
        appointmentDao = new AppointmentDaoImpl(jdbc);
    }

    @Test
    void cancellationUpdateStoresMetadataAndClearsSeatTogether() {
        LocalDateTime cancelledAt = LocalDateTime.of(2026, 12, 14, 10, 15);

        appointmentDao.updateCancellation(APPOINTMENT_ID, cancelledAt, AppointmentCancelledBy.PATIENT, "changed plans");

        verify(jdbc).update("UPDATE appointments SET status=?, seat_no=NULL, cancelled_at=?, cancelled_by=?, cancel_reason=? WHERE id=?",
                AppointmentStatus.CANCELLED.name(), java.sql.Timestamp.valueOf(cancelledAt),
                AppointmentCancelledBy.PATIENT.name(), "changed plans", APPOINTMENT_ID);
    }

    @Test
    void genericStatusUpdateCannotBypassCancellationMetadata() {
        assertThatThrownBy(() -> appointmentDao.updateStatus(APPOINTMENT_ID, AppointmentStatus.CANCELLED))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cancellation service");
        verifyNoInteractions(jdbc);
    }

    @Test
    void rescheduleWritesNewSlotSeatStatusAndOptionalCountInOneUpdate() {
        LocalDate date = LocalDate.of(2026, 12, 15);
        appointmentDao.updateReschedule(APPOINTMENT_ID, 14, 7, date,
                LocalTime.of(10, 0), LocalTime.of(11, 0), 3, AppointmentStatus.CONFIRMED, true);

        verify(jdbc).update("UPDATE appointments SET doctor_id=?, schedule_id=?, date=?, time=?, end_time=?, seat_no=?, "
                        + "status=?, reschedule_count=reschedule_count+?, reschedule_reason=NULL, "
                        + "reschedule_requested_at=NULL WHERE id=?",
                14, 7, java.sql.Date.valueOf(date), java.sql.Time.valueOf(LocalTime.of(10, 0)),
                java.sql.Time.valueOf(LocalTime.of(11, 0)), 3, AppointmentStatus.CONFIRMED.name(), 1, APPOINTMENT_ID);
    }

    @Test
    void forcedRescheduleRequestClearsSeatAndStoresReasonAndTimestampTogether() {
        LocalDateTime requestedAt = LocalDateTime.of(2026, 12, 14, 9, 30);
        appointmentDao.markPendingReschedule(APPOINTMENT_ID,
                org.example.clinic.entity.RescheduleReason.DOCTOR_ABSENT, requestedAt);

        verify(jdbc).update("UPDATE appointments SET status=?, seat_no=NULL, reschedule_reason=?, "
                        + "reschedule_requested_at=? WHERE id=?",
                AppointmentStatus.PENDING_RESCHEDULE.name(), "DOCTOR_ABSENT",
                java.sql.Timestamp.valueOf(requestedAt), APPOINTMENT_ID);
    }

    @Test
    void endOfDayCandidateQueryOnlySelectsConfirmedRowsAndIncludesDoneQueueFlag() {
        LocalDate throughDate = LocalDate.of(2026, 12, 14);

        appointmentDao.findConfirmedThroughDateWithQueueStatus(throughDate);

        org.mockito.ArgumentCaptor<String> sql = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(jdbc).query(sql.capture(), org.mockito.ArgumentMatchers.any(org.springframework.jdbc.core.RowMapper.class),
                org.mockito.ArgumentMatchers.eq("CONFIRMED"),
                org.mockito.ArgumentMatchers.eq(java.sql.Date.valueOf(throughDate)));
        assertThat(sql.getValue()).contains("LEFT JOIN queue q ON q.appointment_id=a.id")
                .contains("CASE WHEN q.status='DONE' THEN TRUE ELSE FALSE END AS queue_done")
                .contains("WHERE a.status=? AND a.date<=?");
    }

    @Test
    void unansweredRescheduleQueryUsesParameterizedCutoffAndOnlyPendingRows() {
        LocalDateTime cutoff = LocalDateTime.of(2026, 12, 1, 9, 30);

        appointmentDao.findPendingRescheduleRequestedBefore(cutoff);

        verify(jdbc).query(org.mockito.ArgumentMatchers.eq(
                        "SELECT id FROM appointments WHERE status=? AND reschedule_requested_at<? ORDER BY id"),
                org.mockito.ArgumentMatchers.any(org.springframework.jdbc.core.RowMapper.class),
                org.mockito.ArgumentMatchers.eq("PENDING_RESCHEDULE"),
                org.mockito.ArgumentMatchers.eq(java.sql.Timestamp.valueOf(cutoff)));
    }
}
