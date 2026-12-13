package org.example.clinic.dao;

import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.AppointmentStatus;
import org.example.clinic.entity.AppointmentType;
import org.example.clinic.entity.Specialization;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.contains;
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
    void cancellingThroughStatusUpdateClearsSeatInSameUpdate() {
        appointmentDao.updateStatus(APPOINTMENT_ID, AppointmentStatus.CANCELLED);

        verify(jdbc).update("UPDATE appointments SET status=?, seat_no=NULL WHERE id=?",
                AppointmentStatus.CANCELLED.name(), APPOINTMENT_ID);
    }

    @Test
    void genericUpdateOfCancelledAppointmentPersistsNullSeat() {
        Appointment appointment = Appointment.builder()
                .id(APPOINTMENT_ID)
                .patientId(12)
                .doctorId(5)
                .type(AppointmentType.SPECIALIST)
                .specialization(Specialization.GENERAL)
                .date(LocalDate.of(2026, 12, 14))
                .time(LocalTime.of(10, 0))
                .scheduleId(8)
                .seatNo(3)
                .status(AppointmentStatus.CANCELLED)
                .build();
        ArgumentCaptor<Object[]> parameters = ArgumentCaptor.forClass(Object[].class);

        appointmentDao.update(appointment);

        verify(jdbc).update(contains("schedule_id=?, seat_no=?, status=?"), parameters.capture());
        assertThat(parameters.getValue()[11]).isNull();
    }
}
