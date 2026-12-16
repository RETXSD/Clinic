package org.example.clinic.service;

import org.example.clinic.config.ClinicTime;
import org.example.clinic.dao.DoctorScheduleDao;
import org.example.clinic.dao.DoctorTimeOffDao;
import org.example.clinic.entity.Doctor;
import org.example.clinic.entity.DoctorTimeOff;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DoctorTimeOffServiceTest {
    private static final int DOCTOR_ID = 7;
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 16);

    @Mock private DoctorTimeOffDao timeOffDao;
    @Mock private DoctorScheduleDao scheduleDao;
    @Mock private DoctorService doctorService;
    @Mock private AppointmentService appointmentService;
    @Mock private ClinicTime clinicTime;

    private DoctorTimeOffService service;

    @BeforeEach
    void setUp() {
        org.mockito.Mockito.lenient().when(clinicTime.today()).thenReturn(TODAY);
        org.mockito.Mockito.lenient().when(clinicTime.nowDateTime()).thenReturn(TODAY.atTime(10, 30));
        org.mockito.Mockito.lenient().when(clinicTime.now()).thenReturn(LocalTime.of(10, 30));
        org.mockito.Mockito.lenient().when(doctorService.findById(DOCTOR_ID))
                .thenReturn(Optional.of(Doctor.builder().id(DOCTOR_ID).build()));
        service = new DoctorTimeOffService(timeOffDao, scheduleDao, doctorService, appointmentService, clinicTime);
    }

    @Test
    void validRangeLocksSchedulesChecksOverlapInsertsThenFindsAffectedAppointments() {
        LocalDate from = TODAY.plusDays(2);
        LocalDate to = from.plusDays(2);
        when(appointmentService.findAffectedByDoctorTimeOff(DOCTOR_ID, from, to, TODAY, LocalTime.of(10, 30)))
                .thenReturn(List.of(31, 32));

        List<Integer> affected = service.create(DOCTOR_ID, from, to, "  Leave  ");

        assertThat(affected).containsExactly(31, 32);
        InOrder order = inOrder(scheduleDao, timeOffDao, appointmentService);
        order.verify(scheduleDao).lockIdsByDoctorId(DOCTOR_ID);
        order.verify(timeOffDao).existsOverlap(DOCTOR_ID, from, to);
        org.mockito.ArgumentCaptor<DoctorTimeOff> saved = org.mockito.ArgumentCaptor.forClass(DoctorTimeOff.class);
        order.verify(timeOffDao).save(saved.capture());
        assertThat(saved.getValue().getReason()).isEqualTo("Leave");
        assertThat(saved.getValue().getCreatedAt()).isEqualTo(TODAY.atTime(10, 30));
        order.verify(appointmentService).findAffectedByDoctorTimeOff(DOCTOR_ID, from, to, TODAY, LocalTime.of(10, 30));
    }

    @Test
    void rejectsInvalidRangesAndOverlapsBeforeSaving() {
        assertThatThrownBy(() -> service.create(DOCTOR_ID, null, TODAY, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Choose a start and end date.");
        assertThatThrownBy(() -> service.create(DOCTOR_ID, TODAY.plusDays(2), TODAY.plusDays(1), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("End date must be on or after start date.");
        assertThatThrownBy(() -> service.create(DOCTOR_ID, TODAY.minusDays(2), TODAY.minusDays(1), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("End date must be today or later.");
        assertThatThrownBy(() -> service.create(DOCTOR_ID, TODAY, TODAY.plusDays(60), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("A time off range cannot exceed 60 days.");

        LocalDate from = TODAY.plusDays(1);
        LocalDate to = from.plusDays(1);
        when(timeOffDao.existsOverlap(DOCTOR_ID, from, to)).thenReturn(true);
        assertThatThrownBy(() -> service.create(DOCTOR_ID, from, to, null))
                .isInstanceOf(IllegalStateException.class).hasMessage("This time off overlaps an existing date range.");
        verify(timeOffDao, never()).save(any());
    }

    @Test
    void unknownDoctorAndForeignTimeOffAreNotFound() {
        when(doctorService.findById(99)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.create(99, TODAY, TODAY, null))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(exception -> ((ResponseStatusException) exception).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);

        when(timeOffDao.findById(44)).thenReturn(Optional.of(DoctorTimeOff.builder()
                .id(44).doctorId(8).dateFrom(TODAY).dateTo(TODAY).build()));
        assertThatThrownBy(() -> service.delete(DOCTOR_ID, 44))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(exception -> ((ResponseStatusException) exception).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        verify(timeOffDao, never()).deleteById(44);
    }

    @Test
    void expandsOnlyTimeOffDatesInsideRequestedWindow() {
        LocalDate from = TODAY;
        LocalDate to = TODAY.plusDays(13);
        when(timeOffDao.findOverlappingForDoctors(List.of(DOCTOR_ID), from, to)).thenReturn(List.of(
                DoctorTimeOff.builder().doctorId(DOCTOR_ID).dateFrom(from.minusDays(2)).dateTo(from.plusDays(1)).build(),
                DoctorTimeOff.builder().doctorId(DOCTOR_ID).dateFrom(to).dateTo(to.plusDays(2)).build()));

        assertThat(service.findUnavailableDates(List.of(DOCTOR_ID), from, to))
                .containsExactlyInAnyOrder(new DoctorDateKey(DOCTOR_ID, from),
                        new DoctorDateKey(DOCTOR_ID, from.plusDays(1)), new DoctorDateKey(DOCTOR_ID, to));
    }
}
