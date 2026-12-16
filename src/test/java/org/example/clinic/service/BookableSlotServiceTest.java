package org.example.clinic.service;

import org.example.clinic.config.ClinicTime;
import org.example.clinic.dao.ScheduleDateKey;
import org.example.clinic.entity.DayOfWeek;
import org.example.clinic.entity.Doctor;
import org.example.clinic.entity.DoctorSchedule;
import org.example.clinic.entity.Specialization;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BookableSlotServiceTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 14); // Monday

    @Mock private DoctorService doctorService;
    @Mock private AppointmentService appointmentService;
    @Mock private DoctorTimeOffService doctorTimeOffService;

    private BookableSlotService bookableSlotService;

    @BeforeEach
    void setUp() {
        ClinicTime clinicTime = new ClinicTime(
                Clock.fixed(Instant.parse("2026-12-14T02:00:00Z"), ZoneId.of("UTC")), "Asia/Jakarta");
        bookableSlotService = new BookableSlotService(doctorService, appointmentService,
                doctorTimeOffService, clinicTime, 14);
        lenient().when(doctorTimeOffService.findUnavailableDates(anyCollection(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any())).thenReturn(Set.of());
    }

    @Test
    void buildsWeekdaySlotsInsideBothHorizonBoundariesAndCalculatesRemainingCapacity() {
        Doctor alice = doctor(1, "Alice", true, Specialization.CARDIOLOGY);
        Doctor bob = doctor(2, "Bob", true, Specialization.CARDIOLOGY);
        when(doctorService.findAllActive()).thenReturn(List.of(alice, bob));
        when(doctorService.findSchedulesByDoctorIds(List.of(1, 2))).thenReturn(List.of(
                schedule(10, 1, DayOfWeek.MONDAY, "10:00", "11:00", 5),
                schedule(11, 2, DayOfWeek.MONDAY, "10:00", "11:00", 3),
                schedule(12, 1, DayOfWeek.TUESDAY, "08:00", "09:00", 2),
                schedule(13, 1, DayOfWeek.SUNDAY, "07:00", "08:00", 4)));
        when(appointmentService.countNonCancelledByScheduleAndDate(anyCollection(), eq(TODAY), eq(TODAY.plusDays(13))))
                .thenReturn(Map.of(
                        new ScheduleDateKey(10, TODAY), 2L,
                        new ScheduleDateKey(11, TODAY), 3L,
                        new ScheduleDateKey(12, TODAY.plusDays(1)), 1L));

        List<BookableSlot> slots = bookableSlotService.findBookable(Specialization.CARDIOLOGY);

        assertThat(slots).extracting(BookableSlot::date)
                .contains(TODAY, TODAY.plusDays(1), TODAY.plusDays(6), TODAY.plusDays(7),
                        TODAY.plusDays(13));
        assertThat(slots).allSatisfy(slot -> {
            assertThat(slot.date().isBefore(TODAY)).isFalse();
            assertThat(slot.date().isAfter(TODAY.plusDays(13))).isFalse();
        });
        BookableSlot available = slots.stream().filter(slot -> slot.scheduleId() == 10 && slot.date().equals(TODAY))
                .findFirst().orElseThrow();
        assertThat(available.remaining()).isEqualTo(3);
        assertThat(available.full()).isFalse();
        BookableSlot full = slots.stream().filter(slot -> slot.scheduleId() == 11 && slot.date().equals(TODAY))
                .findFirst().orElseThrow();
        assertThat(full.remaining()).isZero();
        assertThat(full.full()).isTrue();
        assertThat(slots).noneMatch(slot -> slot.date().equals(TODAY.plusDays(14)));
        verify(appointmentService).countNonCancelledByScheduleAndDate(anyCollection(), eq(TODAY), eq(TODAY.plusDays(13)));
    }

    @Test
    void dropsSchedulesThatHaveAlreadyStartedToday() {
        Doctor alice = doctor(1, "Alice", true, Specialization.GENERAL);
        when(doctorService.findAllActive()).thenReturn(List.of(alice));
        when(doctorService.findSchedulesByDoctorIds(List.of(1))).thenReturn(List.of(
                schedule(1, 1, DayOfWeek.MONDAY, "08:00", "09:00", 3),
                schedule(2, 1, DayOfWeek.MONDAY, "09:00", "10:00", 3),
                schedule(3, 1, DayOfWeek.MONDAY, "09:01", "10:00", 3)));
        when(appointmentService.countNonCancelledByScheduleAndDate(anyCollection(), eq(TODAY), eq(TODAY.plusDays(13))))
                .thenReturn(Map.of());

        List<BookableSlot> todaySlots = bookableSlotService.findBookable(Specialization.GENERAL).stream()
                .filter(slot -> slot.date().equals(TODAY)).toList();

        assertThat(todaySlots).extracting(BookableSlot::scheduleId).containsExactly(3);
    }

    @Test
    void excludesInactiveDoctorsAndDoctorsWithAnotherSpecialization() {
        when(doctorService.findAllActive()).thenReturn(List.of(
                doctor(1, "Active", true, Specialization.GENERAL),
                doctor(2, "Inactive", false, Specialization.GENERAL),
                doctor(3, "Other specialty", true, Specialization.CARDIOLOGY)));
        when(doctorService.findSchedulesByDoctorIds(List.of(1))).thenReturn(List.of(
                schedule(1, 1, DayOfWeek.MONDAY, "10:00", "11:00", 2),
                schedule(2, 2, DayOfWeek.MONDAY, "10:00", "11:00", 2),
                schedule(3, 3, DayOfWeek.MONDAY, "10:00", "11:00", 2)));
        when(appointmentService.countNonCancelledByScheduleAndDate(anyCollection(), eq(TODAY), eq(TODAY.plusDays(13))))
                .thenReturn(Map.of());

        List<BookableSlot> slots = bookableSlotService.findBookable(Specialization.GENERAL);

        assertThat(slots).allMatch(slot -> slot.doctorId() == 1);
        verify(doctorService).findSchedulesByDoctorIds(List.of(1));
    }

    @Test
    void sortsByDateThenStartTimeThenDoctorNameAndUsesOneGroupedCountQuery() {
        Doctor zed = doctor(1, "Zed", true, Specialization.GENERAL);
        Doctor alice = doctor(2, "Alice", true, Specialization.GENERAL);
        Doctor bob = doctor(3, "Bob", true, Specialization.GENERAL);
        when(doctorService.findAllActive()).thenReturn(List.of(zed, alice, bob));
        when(doctorService.findSchedulesByDoctorIds(List.of(1, 2, 3))).thenReturn(List.of(
                schedule(1, 1, DayOfWeek.MONDAY, "11:00", "12:00", 2),
                schedule(2, 1, DayOfWeek.MONDAY, "10:00", "11:00", 2),
                schedule(3, 2, DayOfWeek.MONDAY, "10:00", "11:00", 2),
                schedule(4, 3, DayOfWeek.MONDAY, "11:00", "12:00", 2)));
        when(appointmentService.countNonCancelledByScheduleAndDate(anyCollection(), eq(TODAY), eq(TODAY.plusDays(13))))
                .thenReturn(Map.of());

        List<BookableSlot> todaySlots = bookableSlotService.findBookable(Specialization.GENERAL).stream()
                .filter(slot -> slot.date().equals(TODAY)).toList();

        assertThat(todaySlots).extracting(BookableSlot::scheduleId).containsExactly(3, 2, 4, 1);
        verify(appointmentService).countNonCancelledByScheduleAndDate(anyCollection(), eq(TODAY), eq(TODAY.plusDays(13)));
    }

    @Test
    void doesNotQuerySchedulesWhenNoDoctorsMatch() {
        when(doctorService.findAllActive()).thenReturn(List.of(doctor(1, "Other", true, Specialization.CARDIOLOGY)));

        assertThat(bookableSlotService.findBookable(Specialization.GENERAL)).isEmpty();

        verify(doctorService, never()).findSchedulesByDoctorIds(anyCollection());
        verifyNoInteractions(appointmentService);
    }

    @Test
    void removesDatesThatFallWithinDoctorTimeOff() {
        Doctor doctor = doctor(1, "Alice", true, Specialization.GENERAL);
        LocalDate absentDate = TODAY.plusDays(1);
        when(doctorService.findAllActive()).thenReturn(List.of(doctor));
        when(doctorService.findSchedulesByDoctorIds(List.of(1))).thenReturn(List.of(
                schedule(8, 1, DayOfWeek.TUESDAY, "10:00", "11:00", 4)));
        when(doctorTimeOffService.findUnavailableDates(anyCollection(), eq(TODAY), eq(TODAY.plusDays(13))))
                .thenReturn(Set.of(new DoctorDateKey(1, absentDate)));

        List<BookableSlot> slots = bookableSlotService.findBookable(Specialization.GENERAL);

        assertThat(slots).noneMatch(slot -> slot.date().equals(absentDate));
    }

    private Doctor doctor(int id, String name, boolean active, Specialization specialization) {
        return Doctor.builder().id(id).name(name).active(active).specialization(specialization).build();
    }

    private DoctorSchedule schedule(int id, int doctorId, DayOfWeek day, String start, String end, int quota) {
        return DoctorSchedule.builder().id(id).doctorId(doctorId).dayOfWeek(day)
                .startTime(LocalTime.parse(start)).endTime(LocalTime.parse(end)).quota(quota).build();
    }
}
