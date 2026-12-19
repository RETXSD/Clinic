package org.example.clinic.controller;

import org.example.clinic.config.SecurityConfig;
import org.example.clinic.security.AccessDeniedAuditLogger;
import org.example.clinic.security.ClinicPrincipal;
import org.example.clinic.entity.DayOfWeek;
import org.example.clinic.entity.Doctor;
import org.example.clinic.entity.DoctorSchedule;
import org.example.clinic.entity.DoctorTimeOff;
import org.example.clinic.entity.RescheduleReason;
import org.example.clinic.entity.Role;
import org.example.clinic.entity.Specialization;
import org.example.clinic.entity.User;
import org.example.clinic.service.AppointmentService;
import org.example.clinic.service.ClinicUserDetailsService;
import org.example.clinic.service.DoctorAccountService;
import org.example.clinic.service.DoctorService;
import org.example.clinic.service.DoctorTimeOffService;
import org.example.clinic.service.ForcedRescheduleService;
import org.example.clinic.service.LoginAttemptService;
import org.example.clinic.service.MedicineService;
import org.example.clinic.service.NotificationService;
import org.example.clinic.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(
        controllers = AdminController.class,
        properties = {"spring.security.user.name=test", "spring.security.user.password=test",
                "clinic.operating-hours=08:00–22:00"}
)
@Import({SecurityConfig.class, GlobalExceptionHandler.class, AccessDeniedAuditLogger.class})
class AdminDoctorScheduleControllerTest {

    private static final Integer DOCTOR_ID = 5;
    private static final String ADMIN_EMAIL = "admin@example.com";
    private static final String SCHEDULES_URL = "/admin/doctors/5/schedules";

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private ClinicUserDetailsService clinicUserDetailsService;
    @MockBean
    private LoginAttemptService loginAttemptService;
    @MockBean
    private UserService userService;
    @MockBean
    private DoctorService doctorService;
    @MockBean
    private DoctorAccountService doctorAccountService;
    @MockBean
    private MedicineService medicineService;
    @MockBean
    private AppointmentService appointmentService;
    @MockBean
    private NotificationService notificationService;
    @MockBean private DoctorTimeOffService doctorTimeOffService;
    @MockBean private ForcedRescheduleService forcedRescheduleService;

    @BeforeEach
    void setUp() {
        when(userService.findByEmail(ADMIN_EMAIL)).thenReturn(Optional.of(User.builder()
                .id(1).name("Admin User").email(ADMIN_EMAIL).role(Role.ADMIN).build()));
        when(doctorService.findById(DOCTOR_ID)).thenReturn(Optional.of(doctor(DOCTOR_ID)));
        when(doctorService.findSchedulesByDoctorId(DOCTOR_ID)).thenReturn(List.of());
        when(doctorTimeOffService.findByDoctorId(DOCTOR_ID)).thenReturn(List.of());
        when(notificationService.countUnread(1)).thenReturn(0);
    }

    @Test
    void schedulePageListsRowsByDayAndStartTime() throws Exception {
        DoctorSchedule tuesdayLate = schedule(3, DayOfWeek.TUESDAY, "13:00", "14:00");
        DoctorSchedule monday = schedule(1, DayOfWeek.MONDAY, "09:00", "10:00");
        DoctorSchedule tuesdayEarly = schedule(2, DayOfWeek.TUESDAY, "09:00", "10:00");
        when(doctorService.findSchedulesByDoctorId(DOCTOR_ID))
                .thenReturn(List.of(tuesdayLate, monday, tuesdayEarly));

        mockMvc.perform(get(SCHEDULES_URL).with(admin()))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/doctor-schedules"))
                .andExpect(model().attribute("schedules", List.of(monday, tuesdayEarly, tuesdayLate)))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Clinic hours 08:00–22:00")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Patients per time range")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("data-modal-open=\"edit-schedule-1\"")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(SCHEDULES_URL + "/1/edit")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(SCHEDULES_URL + "/copy")));
    }

    @Test
    void editSubmitsTheNewWeekdayAndHours() throws Exception {
        mockMvc.perform(post(SCHEDULES_URL + "/8/edit").with(admin()).with(csrf())
                        .param("dayOfWeek", "FRIDAY").param("startTime", "08:00").param("endTime", "12:30:00"))
                .andExpect(redirectedUrl(SCHEDULES_URL))
                .andExpect(flash().attribute("successMsg", "Doctor schedule updated."));
        verify(doctorService).updateScheduleHours(5, 8, DayOfWeek.FRIDAY,
                LocalTime.of(8, 0), LocalTime.of(12, 30));
    }

    @Test
    void copyPassesEverySelectedDayInOneRequest() throws Exception {
        when(doctorService.copyScheduleHours(5, DayOfWeek.MONDAY,
                List.of(DayOfWeek.THURSDAY, DayOfWeek.SATURDAY))).thenReturn(6);

        mockMvc.perform(post(SCHEDULES_URL + "/copy").with(admin()).with(csrf())
                        .param("sourceDay", "MONDAY").param("destinationDays", "THURSDAY", "SATURDAY"))
                .andExpect(redirectedUrl(SCHEDULES_URL))
                .andExpect(flash().attribute("successMsg", "Copied 6 time ranges."));
        verify(doctorService).copyScheduleHours(5, DayOfWeek.MONDAY, List.of(DayOfWeek.THURSDAY, DayOfWeek.SATURDAY));
    }

    @Test
    void editAndCopyRequireCsrf() throws Exception {
        mockMvc.perform(post(SCHEDULES_URL + "/8/edit").with(admin())
                        .param("dayOfWeek", "FRIDAY").param("startTime", "08:00").param("endTime", "12:30"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(SCHEDULES_URL + "/copy").with(admin())
                        .param("sourceDay", "MONDAY").param("destinationDays", "FRIDAY"))
                .andExpect(status().isForbidden());
        verify(doctorService, never()).updateScheduleHours(any(), any(), any(), any(), any());
        verify(doctorService, never()).copyScheduleHours(any(), any(), any());
    }

    @Test
    void doctorsPageShowsScheduleLinkAndNoScheduleBadge() throws Exception {
        when(doctorService.findAll()).thenReturn(List.of(doctor(DOCTOR_ID)));

        mockMvc.perform(get("/admin/doctors").with(admin()))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/doctors"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("No schedule")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "/admin/doctors/" + DOCTOR_ID + "/schedules")));
    }

    @Test
    void timeOffPageListsPeriodsAndCreateStartsEachForcedRescheduleAfterSavingRange() throws Exception {
        DoctorTimeOff period = DoctorTimeOff.builder().id(8).doctorId(DOCTOR_ID)
                .dateFrom(java.time.LocalDate.of(2026, 12, 20)).dateTo(java.time.LocalDate.of(2026, 12, 21))
                .reason("Leave").build();
        when(doctorTimeOffService.findByDoctorId(DOCTOR_ID)).thenReturn(List.of(period));
        mockMvc.perform(get("/admin/doctors/5/time-off").with(admin()))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/doctor-time-off"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("2026-12-20")));

        when(doctorTimeOffService.create(org.mockito.ArgumentMatchers.eq(DOCTOR_ID), any(), any(),
                org.mockito.ArgumentMatchers.eq("Leave")))
                .thenReturn(List.of(101, 102));
        mockMvc.perform(post("/admin/doctors/5/time-off/create").with(admin()).with(csrf())
                        .param("date_from", "2026-12-20").param("date_to", "2026-12-21").param("reason", "Leave"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/doctors/5/time-off"))
                .andExpect(flash().attribute("successMsg", "2 appointments need rescheduling; the patients were notified"));
        verify(forcedRescheduleService).start(101, RescheduleReason.DOCTOR_ABSENT);
        verify(forcedRescheduleService).start(102, RescheduleReason.DOCTOR_ABSENT);
    }

    @Test
    void timeOffBadDateIsFlashedAndPostRequiresCsrf() throws Exception {
        mockMvc.perform(post("/admin/doctors/5/time-off/create").with(admin()).with(csrf())
                        .param("date_from", "tomorrow").param("date_to", "2026-12-21"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("errorMsg", "Start date must use YYYY-MM-DD format."));

        mockMvc.perform(post("/admin/doctors/5/time-off/create").with(admin())
                        .param("date_from", "2026-12-20").param("date_to", "2026-12-21"))
                .andExpect(status().isForbidden());
    }

    @Test
    void oneFailedForcedRescheduleDoesNotStopOtherAppointmentsOrUndoTimeOff() throws Exception {
        when(doctorTimeOffService.create(org.mockito.ArgumentMatchers.eq(DOCTOR_ID), any(), any(), any()))
                .thenReturn(List.of(101, 102, 103, 104, 105));
        doThrow(new IllegalStateException("stale status"))
                .when(forcedRescheduleService).start(103, RescheduleReason.DOCTOR_ABSENT);

        mockMvc.perform(post("/admin/doctors/5/time-off/create").with(admin()).with(csrf())
                        .param("date_from", "2026-12-20").param("date_to", "2026-12-20"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("successMsg", "4 appointments need rescheduling; the patients were notified"));

        verify(forcedRescheduleService).start(101, RescheduleReason.DOCTOR_ABSENT);
        verify(forcedRescheduleService).start(102, RescheduleReason.DOCTOR_ABSENT);
        verify(forcedRescheduleService).start(104, RescheduleReason.DOCTOR_ABSENT);
        verify(forcedRescheduleService).start(105, RescheduleReason.DOCTOR_ABSENT);
    }

    @Test
    void createScheduleAcceptsHourMinuteAndSecondTimeFormats() throws Exception {
        mockMvc.perform(post(SCHEDULES_URL + "/create")
                        .with(admin()).with(csrf())
                        .param("dayOfWeek", "monday")
                        .param("startTime", "09:15")
                        .param("endTime", "12:30:45")
                        .param("quota", "12"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(SCHEDULES_URL))
                .andExpect(flash().attribute("successMsg", "Doctor schedule added."));

        org.mockito.ArgumentCaptor<DoctorSchedule> captor =
                org.mockito.ArgumentCaptor.forClass(DoctorSchedule.class);
        verify(doctorService).saveSchedule(captor.capture());
        assertThat(captor.getValue().getDoctorId()).isEqualTo(DOCTOR_ID);
        assertThat(captor.getValue().getDayOfWeek()).isEqualTo(DayOfWeek.MONDAY);
        assertThat(captor.getValue().getStartTime()).isEqualTo(LocalTime.of(9, 15));
        assertThat(captor.getValue().getEndTime()).isEqualTo(LocalTime.of(12, 30, 45));
        assertThat(captor.getValue().getQuota()).isEqualTo(12);
    }

    @ParameterizedTest
    @CsvSource({
            "FUNDAY,09:00,10:00",
            "MONDAY,25:00,10:00",
            "MONDAY,09:00,invalid"
    })
    void invalidDayOrTimeIsFlashedInsteadOfReturningBadRequest(String day, String start, String end)
            throws Exception {
        mockMvc.perform(post(SCHEDULES_URL + "/create")
                        .with(admin()).with(csrf())
                        .param("dayOfWeek", day)
                        .param("startTime", start)
                        .param("endTime", end)
                        .param("quota", "10"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(SCHEDULES_URL))
                .andExpect(flash().attributeExists("errorMsg"));

        verify(doctorService, never()).saveSchedule(any(DoctorSchedule.class));
    }

    @Test
    void unknownDoctorReturnsNotFoundView() throws Exception {
        when(doctorService.findById(999)).thenReturn(Optional.empty());

        mockMvc.perform(get("/admin/doctors/999/schedules").with(admin()))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
    }

    @Test
    void deleteDoctorFlashesTheUpcomingAppointmentsMessage() throws Exception {
        doThrow(new IllegalStateException("This doctor has upcoming appointments. Deactivate the doctor instead, or cancel the appointments first."))
                .when(doctorService).deleteById(DOCTOR_ID);

        mockMvc.perform(post("/admin/doctors/" + DOCTOR_ID + "/delete").with(admin()).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/doctors"))
                .andExpect(flash().attribute("errorMsg",
                        "This doctor has upcoming appointments. Deactivate the doctor instead, or cancel the appointments first."));

        verify(doctorService).deleteById(DOCTOR_ID);
    }

    @Test
    void deleteUnknownDoctorRendersNotFoundView() throws Exception {
        doThrow(new ResponseStatusException(HttpStatus.NOT_FOUND))
                .when(doctorService).deleteById(999);

        mockMvc.perform(post("/admin/doctors/999/delete").with(admin()).with(csrf()))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
    }

    @Test
    void forgedScheduleDeleteReturnsNotFoundView() throws Exception {
        doThrow(new ResponseStatusException(HttpStatus.NOT_FOUND))
                .when(doctorService).deleteSchedule(DOCTOR_ID, 27);

        mockMvc.perform(post(SCHEDULES_URL + "/27/delete").with(admin()).with(csrf()))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));

        verify(doctorService).deleteSchedule(DOCTOR_ID, 27);
    }

    @Test
    void unexpectedScheduleFailureUsesGenericFlashMessage() throws Exception {
        doThrow(new IllegalStateException("database detail"))
                .when(doctorService).saveSchedule(any(DoctorSchedule.class));

        mockMvc.perform(post(SCHEDULES_URL + "/create")
                        .with(admin()).with(csrf())
                        .param("dayOfWeek", "MONDAY")
                        .param("startTime", "09:00")
                        .param("endTime", "10:00"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("errorMsg", "Could not save the schedule. Please try again."));
    }

    @Test
    void deletingScheduleRedirectsWithSuccessMessage() throws Exception {
        mockMvc.perform(post(SCHEDULES_URL + "/27/delete").with(admin()).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(SCHEDULES_URL))
                .andExpect(flash().attribute("successMsg", "Doctor schedule deleted."));

        verify(doctorService).deleteSchedule(DOCTOR_ID, 27);
    }

    @Test
    void deleteWithUpcomingAppointmentsShowsTheBusinessMessage() throws Exception {
        doThrow(new IllegalStateException("This schedule has upcoming appointments and cannot be deleted."))
                .when(doctorService).deleteSchedule(DOCTOR_ID, 27);

        mockMvc.perform(post(SCHEDULES_URL + "/27/delete").with(admin()).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(SCHEDULES_URL))
                .andExpect(flash().attribute("errorMsg",
                        "This schedule has upcoming appointments and cannot be deleted."));
    }

    @Test
    void updateQuotaEndpointSavesAndShowsSuccess() throws Exception {
        mockMvc.perform(post(SCHEDULES_URL + "/27/quota").with(admin()).with(csrf())
                        .param("quota", "18"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(SCHEDULES_URL))
                .andExpect(flash().attribute("successMsg", "Schedule quota updated."));

        verify(doctorService).updateScheduleQuota(DOCTOR_ID, 27, 18);
    }

    @Test
    void invalidQuotaIsFlashedOnUpdateEndpoint() throws Exception {
        doThrow(new IllegalArgumentException("Patients per time range must be between 1 and 500."))
                .when(doctorService).updateScheduleQuota(DOCTOR_ID, 27, 501);

        mockMvc.perform(post(SCHEDULES_URL + "/27/quota").with(admin()).with(csrf())
                        .param("quota", "501"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(SCHEDULES_URL))
                .andExpect(flash().attribute("errorMsg", "Patients per time range must be between 1 and 500."));
    }

    @Test
    void updateQuotaEndpointIsAdminOnly() throws Exception {
        mockMvc.perform(post(SCHEDULES_URL + "/27/quota")
                        .with(user("doctor@example.com").roles("DOCTOR")).with(csrf())
                        .param("quota", "18"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(SCHEDULES_URL + "/27/quota")
                        .with(user("patient@example.com").roles("PATIENT")).with(csrf())
                        .param("quota", "18"))
                .andExpect(status().isForbidden());

        verify(doctorService, never()).updateScheduleQuota(DOCTOR_ID, 27, 18);
    }

    @Test
    void updateQuotaPostWithoutCsrfIsRejected() throws Exception {
        mockMvc.perform(post(SCHEDULES_URL + "/27/quota").with(admin())
                        .param("quota", "18"))
                .andExpect(status().isForbidden());

        verify(doctorService, never()).updateScheduleQuota(DOCTOR_ID, 27, 18);
    }

    @Test
    void doctorRoleIsDeniedOnAllScheduleEndpoints() throws Exception {
        mockMvc.perform(get(SCHEDULES_URL).with(user("doctor@example.com").roles("DOCTOR")))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(SCHEDULES_URL + "/create")
                        .with(user("doctor@example.com").roles("DOCTOR")).with(csrf())
                        .param("dayOfWeek", "MONDAY").param("startTime", "09:00").param("endTime", "10:00"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(SCHEDULES_URL + "/27/delete")
                        .with(user("doctor@example.com").roles("DOCTOR")).with(csrf()))
                .andExpect(status().isForbidden());

        verify(doctorService, never()).saveSchedule(any(DoctorSchedule.class));
        verify(doctorService, never()).deleteSchedule(DOCTOR_ID, 27);
    }

    @Test
    void anonymousIsRedirectedToLoginOnAllScheduleEndpoints() throws Exception {
        MockHttpServletRequestBuilder create = post(SCHEDULES_URL + "/create").with(csrf())
                .param("dayOfWeek", "MONDAY").param("startTime", "09:00").param("endTime", "10:00");
        MockHttpServletRequestBuilder delete = post(SCHEDULES_URL + "/27/delete").with(csrf());

        mockMvc.perform(get(SCHEDULES_URL))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrlPattern("**/login"));
        mockMvc.perform(create)
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrlPattern("**/login"));
        mockMvc.perform(delete)
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrlPattern("**/login"));
    }

    @Test
    void createPostWithoutCsrfIsRejected() throws Exception {
        mockMvc.perform(post(SCHEDULES_URL + "/create").with(admin())
                        .param("dayOfWeek", "MONDAY").param("startTime", "09:00").param("endTime", "10:00"))
                .andExpect(status().isForbidden());

        verify(doctorService, never()).saveSchedule(any(DoctorSchedule.class));
    }

    private RequestPostProcessor admin() {
        return user(new ClinicPrincipal(1, ADMIN_EMAIL, "unused", List.of(() -> "ROLE_ADMIN")));
    }

    private Doctor doctor(Integer id) {
        return Doctor.builder().id(id).name("Dr Test")
                .specialization(Specialization.GENERAL).active(true).build();
    }

    private DoctorSchedule schedule(Integer id, DayOfWeek day, String start, String end) {
        return DoctorSchedule.builder().id(id).doctorId(DOCTOR_ID).dayOfWeek(day)
                .startTime(LocalTime.parse(start)).endTime(LocalTime.parse(end)).quota(10).build();
    }
}
