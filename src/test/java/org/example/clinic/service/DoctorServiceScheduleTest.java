package org.example.clinic.service;

import org.example.clinic.dao.DoctorDao;
import org.example.clinic.dao.DoctorScheduleDao;
import org.example.clinic.entity.DayOfWeek;
import org.example.clinic.entity.Doctor;
import org.example.clinic.entity.DoctorSchedule;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DoctorServiceScheduleTest {

    private static final int DOCTOR_ID = 5;

    @Mock
    private DoctorDao doctorDao;
    @Mock
    private DoctorScheduleDao scheduleDao;
    @InjectMocks
    private DoctorServiceImpl doctorService;

    @Test
    void savesScheduleWhenItDoesNotOverlapOrTouchExistingRows() {
        when(doctorDao.findById(DOCTOR_ID)).thenReturn(Optional.of(Doctor.builder().id(DOCTOR_ID).build()));
        when(scheduleDao.findByDoctorIdAndDay(DOCTOR_ID, DayOfWeek.MONDAY)).thenReturn(List.of(
                schedule(1, DayOfWeek.MONDAY, "09:00", "10:00"),
                schedule(2, DayOfWeek.MONDAY, "12:00", "13:00")));
        DoctorSchedule newSchedule = schedule(null, DayOfWeek.MONDAY, "10:01", "11:59");

        doctorService.saveSchedule(newSchedule);

        ArgumentCaptor<DoctorSchedule> captor = ArgumentCaptor.forClass(DoctorSchedule.class);
        verify(scheduleDao).save(captor.capture());
        assertThat(captor.getValue()).isEqualTo(newSchedule);
    }

    @Test
    void rejectsOverlappingSchedule() {
        when(doctorDao.findById(DOCTOR_ID)).thenReturn(Optional.of(Doctor.builder().id(DOCTOR_ID).build()));
        when(scheduleDao.findByDoctorIdAndDay(DOCTOR_ID, DayOfWeek.MONDAY))
                .thenReturn(List.of(schedule(1, DayOfWeek.MONDAY, "09:30", "10:30")));

        assertThatThrownBy(() -> doctorService.saveSchedule(
                schedule(null, DayOfWeek.MONDAY, "10:00", "11:00")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("overlaps or touches");

        verify(scheduleDao, never()).save(any(DoctorSchedule.class));
    }

    @Test
    void rejectsSchedulesThatTouchAtAnEndpoint() {
        when(doctorDao.findById(DOCTOR_ID)).thenReturn(Optional.of(Doctor.builder().id(DOCTOR_ID).build()));
        when(scheduleDao.findByDoctorIdAndDay(DOCTOR_ID, DayOfWeek.MONDAY))
                .thenReturn(List.of(schedule(1, DayOfWeek.MONDAY, "09:00", "10:00")));

        assertThatThrownBy(() -> doctorService.saveSchedule(
                schedule(null, DayOfWeek.MONDAY, "10:00", "11:00")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("overlaps or touches");

        verify(scheduleDao, never()).save(any(DoctorSchedule.class));
    }

    @ParameterizedTest
    @CsvSource({"10:00,10:00", "11:00,10:00"})
    void rejectsEndTimeThatIsNotAfterStartTime(String start, String end) {
        when(doctorDao.findById(DOCTOR_ID)).thenReturn(Optional.of(Doctor.builder().id(DOCTOR_ID).build()));

        assertThatThrownBy(() -> doctorService.saveSchedule(
                schedule(null, DayOfWeek.MONDAY, start, end)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("End time must be after start time.");

        verify(scheduleDao, never()).findByDoctorIdAndDay(DOCTOR_ID, DayOfWeek.MONDAY);
        verify(scheduleDao, never()).save(any(DoctorSchedule.class));
    }

    @Test
    void rejectsScheduleForUnknownDoctorWithNotFoundStatus() {
        when(doctorDao.findById(DOCTOR_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> doctorService.saveSchedule(
                schedule(null, DayOfWeek.MONDAY, "09:00", "10:00")))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        exception -> assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));

        verify(scheduleDao, never()).save(any(DoctorSchedule.class));
    }

    @Test
    void scheduleListingForUnknownDoctorReturnsNotFoundStatus() {
        when(doctorDao.findById(DOCTOR_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> doctorService.findSchedulesByDoctorId(DOCTOR_ID))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        exception -> assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));

        verify(scheduleDao, never()).findByDoctorId(DOCTOR_ID);
    }

    @Test
    void refusesToDeleteAnotherDoctorsSchedule() {
        when(doctorDao.findById(DOCTOR_ID)).thenReturn(Optional.of(Doctor.builder().id(DOCTOR_ID).build()));
        when(scheduleDao.findById(27)).thenReturn(Optional.of(
                schedule(27, DayOfWeek.FRIDAY, "10:00", "12:00", 8)));

        assertThatThrownBy(() -> doctorService.deleteSchedule(DOCTOR_ID, 27))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        exception -> assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));

        verify(scheduleDao, never()).deleteById(27);
    }

    @Test
    void deletesScheduleOwnedByDoctor() {
        when(doctorDao.findById(DOCTOR_ID)).thenReturn(Optional.of(Doctor.builder().id(DOCTOR_ID).build()));
        when(scheduleDao.findById(27)).thenReturn(Optional.of(
                schedule(27, DayOfWeek.FRIDAY, "10:00", "12:00", DOCTOR_ID)));

        doctorService.deleteSchedule(DOCTOR_ID, 27);

        verify(scheduleDao).deleteById(27);
    }

    private DoctorSchedule schedule(Integer id, DayOfWeek day, String start, String end) {
        return schedule(id, day, start, end, DOCTOR_ID);
    }

    private DoctorSchedule schedule(Integer id, DayOfWeek day, String start, String end, Integer doctorId) {
        return DoctorSchedule.builder()
                .id(id)
                .doctorId(doctorId)
                .dayOfWeek(day)
                .startTime(LocalTime.parse(start))
                .endTime(LocalTime.parse(end))
                .build();
    }
}
