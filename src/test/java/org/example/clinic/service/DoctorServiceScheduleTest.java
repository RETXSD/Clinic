package org.example.clinic.service;

import org.example.clinic.dao.DoctorDao;
import org.example.clinic.dao.DoctorScheduleDao;
import org.example.clinic.config.ClinicTime;
import org.example.clinic.entity.DayOfWeek;
import org.example.clinic.entity.Doctor;
import org.example.clinic.entity.DoctorSchedule;
import org.example.clinic.service.AppointmentService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalTime;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DoctorServiceScheduleTest {

    private static final int DOCTOR_ID = 5;
    private static final LocalDate TODAY = LocalDate.of(2030, 5, 12);

    @Mock
    private DoctorDao doctorDao;
    @Mock
    private DoctorScheduleDao scheduleDao;
    @Mock
    private AppointmentService appointmentService;
    @Mock
    private ClinicTime clinicTime;
    @InjectMocks
    private DoctorServiceImpl doctorService;

    @Test
    void deletingDoctorWithUpcomingConfirmedAppointmentsIsRejected() {
        when(doctorDao.findById(DOCTOR_ID)).thenReturn(Optional.of(Doctor.builder().id(DOCTOR_ID).build()));
        when(clinicTime.today()).thenReturn(TODAY);
        when(appointmentService.countUpcomingByDoctorId(DOCTOR_ID, TODAY)).thenReturn(1L);

        assertThatThrownBy(() -> doctorService.deleteById(DOCTOR_ID))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("This doctor has upcoming appointments. Deactivate the doctor instead, or cancel the appointments first.");

        verify(appointmentService).countUpcomingByDoctorId(DOCTOR_ID, TODAY);
        verify(doctorDao, never()).deleteById(DOCTOR_ID);
    }

    @Test
    void deletingDoctorIsAllowedWhenOnlyCancelledDoneOrPastAppointmentsExist() {
        when(doctorDao.findById(DOCTOR_ID)).thenReturn(Optional.of(Doctor.builder().id(DOCTOR_ID).build()));
        when(clinicTime.today()).thenReturn(TODAY);
        when(appointmentService.countUpcomingByDoctorId(DOCTOR_ID, TODAY)).thenReturn(0L);

        doctorService.deleteById(DOCTOR_ID);

        verify(appointmentService).countUpcomingByDoctorId(DOCTOR_ID, TODAY);
        verify(doctorDao).deleteById(DOCTOR_ID);
    }

    @Test
    void deletingUnknownDoctorReturnsNotFound() {
        when(doctorDao.findById(DOCTOR_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> doctorService.deleteById(DOCTOR_ID))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        exception -> assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));

        verify(appointmentService, never()).countUpcomingByDoctorId(any(), any());
        verify(doctorDao, never()).deleteById(DOCTOR_ID);
    }

    @Test
    void acceptsAdjacentScheduleRanges() {
        stubDoctorLock();
        when(scheduleDao.findByDoctorIdAndDay(DOCTOR_ID, DayOfWeek.MONDAY)).thenReturn(List.of(
                schedule(1, DayOfWeek.MONDAY, "09:00", "10:00"),
                schedule(2, DayOfWeek.MONDAY, "12:00", "13:00")));
        DoctorSchedule newSchedule = schedule(null, DayOfWeek.MONDAY, "10:00", "12:00");

        doctorService.saveSchedule(newSchedule);

        ArgumentCaptor<DoctorSchedule> captor = ArgumentCaptor.forClass(DoctorSchedule.class);
        verify(scheduleDao).save(captor.capture());
        assertThat(captor.getValue()).isEqualTo(newSchedule);
    }

    @Test
    void rejectsPartialScheduleOverlap() {
        stubDoctorLock();
        when(scheduleDao.findByDoctorIdAndDay(DOCTOR_ID, DayOfWeek.MONDAY))
                .thenReturn(List.of(schedule(1, DayOfWeek.MONDAY, "09:30", "10:30")));

        assertThatThrownBy(() -> doctorService.saveSchedule(
                schedule(null, DayOfWeek.MONDAY, "10:00", "11:00")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("overlaps an existing time range");

        verify(scheduleDao, never()).save(any(DoctorSchedule.class));
    }

    @Test
    void rejectsContainingOverlap() {
        stubDoctorLock();
        when(scheduleDao.findByDoctorIdAndDay(DOCTOR_ID, DayOfWeek.MONDAY))
                .thenReturn(List.of(schedule(1, DayOfWeek.MONDAY, "09:00", "10:00")));

        assertThatThrownBy(() -> doctorService.saveSchedule(
                schedule(null, DayOfWeek.MONDAY, "08:00", "11:00")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("overlaps an existing time range");

        verify(scheduleDao, never()).save(any(DoctorSchedule.class));
    }

    @ParameterizedTest
    @CsvSource({"10:00,10:00", "11:00,10:00"})
    void rejectsEndTimeThatIsNotAfterStartTime(String start, String end) {
        stubDoctorLock();

        assertThatThrownBy(() -> doctorService.saveSchedule(
                schedule(null, DayOfWeek.MONDAY, start, end)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("End time must be after start time.");

        verify(scheduleDao, never()).findByDoctorIdAndDay(DOCTOR_ID, DayOfWeek.MONDAY);
        verify(scheduleDao, never()).save(any(DoctorSchedule.class));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 500})
    void acceptsQuotaAtBounds(int quota) {
        stubDoctorLock();
        when(scheduleDao.findByDoctorIdAndDay(DOCTOR_ID, DayOfWeek.MONDAY)).thenReturn(List.of());

        doctorService.saveSchedule(scheduleWithQuota(null, DayOfWeek.MONDAY, "09:00", "10:00", quota));

        verify(scheduleDao).save(any(DoctorSchedule.class));
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullSource
    @ValueSource(ints = {0, 501})
    void rejectsQuotaOutsideBounds(Integer quota) {
        stubDoctorLock();

        assertThatThrownBy(() -> doctorService.saveSchedule(
                scheduleWithQuota(null, DayOfWeek.MONDAY, "09:00", "10:00", quota)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Patients per time range must be between 1 and 500.");

        verify(scheduleDao, never()).findByDoctorIdAndDay(DOCTOR_ID, DayOfWeek.MONDAY);
        verify(scheduleDao, never()).save(any(DoctorSchedule.class));
    }

    @Test
    void rejectsScheduleForUnknownDoctorWithNotFoundStatus() {
        when(doctorDao.lockById(DOCTOR_ID)).thenReturn(Optional.empty());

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
        when(clinicTime.today()).thenReturn(TODAY);
        when(scheduleDao.findById(27)).thenReturn(Optional.of(
                schedule(27, DayOfWeek.FRIDAY, "10:00", "12:00", DOCTOR_ID)));
        when(scheduleDao.countUpcomingAppointments(27, TODAY)).thenReturn(0L);

        doctorService.deleteSchedule(DOCTOR_ID, 27);

        verify(scheduleDao).countUpcomingAppointments(27, TODAY);
        verify(scheduleDao).deleteById(27);
    }

    @Test
    void deleteIsBlockedWhenScheduleHasUpcomingAppointments() {
        when(doctorDao.findById(DOCTOR_ID)).thenReturn(Optional.of(Doctor.builder().id(DOCTOR_ID).build()));
        when(clinicTime.today()).thenReturn(TODAY);
        when(scheduleDao.findById(27)).thenReturn(Optional.of(
                schedule(27, DayOfWeek.FRIDAY, "10:00", "12:00", DOCTOR_ID)));
        when(scheduleDao.countUpcomingAppointments(27, TODAY)).thenReturn(1L);

        assertThatThrownBy(() -> doctorService.deleteSchedule(DOCTOR_ID, 27))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("This schedule has upcoming appointments and cannot be deleted.");

        verify(scheduleDao).countUpcomingAppointments(27, TODAY);
        verify(scheduleDao, never()).deleteById(27);
    }

    @Test
    void updatesScheduleQuota() {
        when(doctorDao.findById(DOCTOR_ID)).thenReturn(Optional.of(Doctor.builder().id(DOCTOR_ID).build()));
        when(scheduleDao.findById(27)).thenReturn(Optional.of(
                schedule(27, DayOfWeek.FRIDAY, "10:00", "12:00", DOCTOR_ID)));

        doctorService.updateScheduleQuota(DOCTOR_ID, 27, 25);

        verify(scheduleDao).updateQuota(27, 25);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullSource
    @ValueSource(ints = {0, 501})
    void rejectsInvalidQuotaUpdate(Integer quota) {
        when(doctorDao.findById(DOCTOR_ID)).thenReturn(Optional.of(Doctor.builder().id(DOCTOR_ID).build()));

        assertThatThrownBy(() -> doctorService.updateScheduleQuota(DOCTOR_ID, 27, quota))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Patients per time range must be between 1 and 500.");

        verify(scheduleDao, never()).updateQuota(27, quota);
    }

    @Test
    void quotaUpdateForUnknownScheduleReturnsNotFound() {
        when(doctorDao.findById(DOCTOR_ID)).thenReturn(Optional.of(Doctor.builder().id(DOCTOR_ID).build()));
        when(scheduleDao.findById(27)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> doctorService.updateScheduleQuota(DOCTOR_ID, 27, 20))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        exception -> assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));

        verify(scheduleDao, never()).updateQuota(27, 20);
    }

    @Test
    void quotaUpdateForAnotherDoctorsScheduleReturnsNotFound() {
        when(doctorDao.findById(DOCTOR_ID)).thenReturn(Optional.of(Doctor.builder().id(DOCTOR_ID).build()));
        when(scheduleDao.findById(27)).thenReturn(Optional.of(
                schedule(27, DayOfWeek.FRIDAY, "10:00", "12:00", 99)));

        assertThatThrownBy(() -> doctorService.updateScheduleQuota(DOCTOR_ID, 27, 20))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        exception -> assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));

        verify(scheduleDao, never()).updateQuota(27, 20);
    }

    @Test
    void editingHoursIgnoresTheCurrentRowAndPreservesItsQuota() {
        DoctorSchedule current = scheduleWithQuota(27, DayOfWeek.MONDAY, "09:00", "12:00", 35);
        stubEdit(current);
        when(scheduleDao.findByDoctorIdAndDay(DOCTOR_ID, DayOfWeek.MONDAY))
                .thenReturn(List.of(current, schedule(28, DayOfWeek.MONDAY, "12:00", "14:00")));

        doctorService.updateScheduleHours(DOCTOR_ID, 27, DayOfWeek.MONDAY, LocalTime.of(8, 0), LocalTime.NOON);

        verify(scheduleDao).update(scheduleWithQuota(27, DayOfWeek.MONDAY, "08:00", "12:00", 35));
    }

    @Test
    void editingBlocksOverlapsOnTheDestinationDay() {
        stubEdit(schedule(27, DayOfWeek.MONDAY, "09:00", "12:00"));
        when(scheduleDao.findByDoctorIdAndDay(DOCTOR_ID, DayOfWeek.TUESDAY))
                .thenReturn(List.of(schedule(28, DayOfWeek.TUESDAY, "11:00", "13:00")));

        assertThatThrownBy(() -> doctorService.updateScheduleHours(
                DOCTOR_ID, 27, DayOfWeek.TUESDAY, LocalTime.of(9, 0), LocalTime.NOON))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("overlaps");
        verify(scheduleDao, never()).update(any());
    }

    @Test
    void editingCannotMoveAnUpcomingAppointment() {
        stubEdit(schedule(27, DayOfWeek.MONDAY, "09:00", "12:00"));
        when(scheduleDao.countUpcomingAppointments(27, TODAY)).thenReturn(1L);

        assertThatThrownBy(() -> doctorService.updateScheduleHours(
                DOCTOR_ID, 27, DayOfWeek.TUESDAY, LocalTime.of(9, 0), LocalTime.NOON))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("upcoming appointments");
        verify(scheduleDao, never()).update(any());
    }

    @Test
    void editingDoesNotChangeAnOpenRescheduleOffer() {
        stubEdit(schedule(27, DayOfWeek.MONDAY, "09:00", "12:00"));
        when(scheduleDao.hasOpenRescheduleOffers(27, TODAY.atTime(8, 0))).thenReturn(true);

        assertThatThrownBy(() -> doctorService.updateScheduleHours(
                DOCTOR_ID, 27, DayOfWeek.TUESDAY, LocalTime.of(9, 0), LocalTime.NOON))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("open reschedule offers");
        verify(scheduleDao, never()).update(any());
    }

    @Test
    void editingAnotherDoctorsScheduleReturnsNotFound() {
        when(scheduleDao.lockById(27)).thenReturn(Optional.of(
                schedule(27, DayOfWeek.MONDAY, "09:00", "12:00", 99)));

        assertThatThrownBy(() -> doctorService.updateScheduleHours(
                DOCTOR_ID, 27, DayOfWeek.TUESDAY, LocalTime.of(9, 0), LocalTime.NOON))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        exception -> assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
        verify(scheduleDao, never()).update(any());
    }

    @Test
    void copiesHoursAcrossDaysWithDefaultQuotaAndSkipsExactMatches() {
        stubDoctorLock();
        when(scheduleDao.findByDoctorIdAndDay(DOCTOR_ID, DayOfWeek.MONDAY)).thenReturn(List.of(
                scheduleWithQuota(3, DayOfWeek.MONDAY, "08:00", "12:00", 50),
                scheduleWithQuota(4, DayOfWeek.MONDAY, "13:00", "17:30", 35)));
        when(scheduleDao.findByDoctorIdAndDay(DOCTOR_ID, DayOfWeek.TUESDAY))
                .thenReturn(List.of(scheduleWithQuota(5, DayOfWeek.TUESDAY, "08:00", "12:00", 20)));

        int count = doctorService.copyScheduleHours(DOCTOR_ID, DayOfWeek.MONDAY,
                List.of(DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.TUESDAY));

        ArgumentCaptor<DoctorSchedule> copies = ArgumentCaptor.forClass(DoctorSchedule.class);
        verify(scheduleDao, times(3)).save(copies.capture());
        assertThat(count).isEqualTo(3);
        assertThat(copies.getAllValues()).containsExactly(
                schedule(null, DayOfWeek.TUESDAY, "13:00", "17:30"),
                schedule(null, DayOfWeek.WEDNESDAY, "08:00", "12:00"),
                schedule(null, DayOfWeek.WEDNESDAY, "13:00", "17:30"));
        verify(scheduleDao, never()).update(any());
    }

    @Test
    void aConflictOnOneDayPreventsAnyCopy() {
        stubDoctorLock();
        when(scheduleDao.findByDoctorIdAndDay(DOCTOR_ID, DayOfWeek.MONDAY))
                .thenReturn(List.of(schedule(2, DayOfWeek.MONDAY, "08:00", "12:00")));
        when(scheduleDao.findByDoctorIdAndDay(DOCTOR_ID, DayOfWeek.TUESDAY)).thenReturn(List.of());
        when(scheduleDao.findByDoctorIdAndDay(DOCTOR_ID, DayOfWeek.WEDNESDAY))
                .thenReturn(List.of(schedule(3, DayOfWeek.WEDNESDAY, "11:00", "13:00")));

        assertThatThrownBy(() -> doctorService.copyScheduleHours(DOCTOR_ID, DayOfWeek.MONDAY,
                List.of(DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("overlaps", "WEDNESDAY");
        verify(scheduleDao, never()).save(any());
    }

    @Test
    void copyRejectsMissingDestinationsAndTheSourceAsADestination() {
        stubDoctorLock();
        assertThatThrownBy(() -> doctorService.copyScheduleHours(DOCTOR_ID, DayOfWeek.MONDAY, List.of()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("at least one destination");
        assertThatThrownBy(() -> doctorService.copyScheduleHours(DOCTOR_ID, DayOfWeek.MONDAY, List.of(DayOfWeek.MONDAY)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("other than the source");
        verify(scheduleDao, never()).save(any());
    }

    private void stubDoctorLock() {
        when(doctorDao.lockById(DOCTOR_ID)).thenReturn(Optional.of(DOCTOR_ID));
    }

    private void stubEdit(DoctorSchedule schedule) {
        when(scheduleDao.lockById(schedule.getId())).thenReturn(Optional.of(schedule));
        when(clinicTime.nowDateTime()).thenReturn(TODAY.atTime(8, 0));
        stubDoctorLock();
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
                .quota(10)
                .build();
    }

    private DoctorSchedule scheduleWithQuota(Integer id, DayOfWeek day, String start, String end, Integer quota) {
        return DoctorSchedule.builder().id(id).doctorId(DOCTOR_ID).dayOfWeek(day)
                .startTime(LocalTime.parse(start)).endTime(LocalTime.parse(end)).quota(quota).build();
    }
}
