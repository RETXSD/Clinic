package org.example.clinic.controller;

import org.example.clinic.config.SecurityConfig;
import org.example.clinic.config.ClinicTime;
import org.example.clinic.security.AccessDeniedAuditLogger;
import org.example.clinic.security.AccessPolicy;
import org.example.clinic.security.ClinicPrincipal;
import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.AppointmentStatus;
import org.example.clinic.entity.Doctor;
import org.example.clinic.entity.PaymentOrder;
import org.example.clinic.entity.Role;
import org.example.clinic.entity.Specialization;
import org.example.clinic.entity.User;
import org.example.clinic.service.AppointmentBookingService;
import org.example.clinic.service.BookableSlotService;
import org.example.clinic.service.AppointmentService;
import org.example.clinic.service.ClinicOfferingService;
import org.example.clinic.service.ClinicUserDetailsService;
import org.example.clinic.service.DeepSeekChatService;
import org.example.clinic.service.DoctorService;
import org.example.clinic.service.DoctorAccountService;
import org.example.clinic.service.MedicalRecordService;
import org.example.clinic.service.MedicineService;
import org.example.clinic.service.LoginAttemptService;
import org.example.clinic.service.NotificationService;
import org.example.clinic.service.PaymentOrderService;
import org.example.clinic.service.QueueService;
import org.example.clinic.service.TransactionService;
import org.example.clinic.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.stream.Stream;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;
import static org.mockito.Mockito.doThrow;

@WebMvcTest(
        controllers = {
                AuthController.class,
                AdminController.class,
                DoctorController.class,
                PatientController.class,
                ReceptionistController.class,
                PaymentController.class
        },
        properties = {"spring.security.user.name=test", "spring.security.user.password=test"}
)
@Import({SecurityConfig.class, GlobalExceptionHandler.class, ClinicTime.class,
        AccessDeniedAuditLogger.class, AccessPolicy.class,
        SecurityConfigMockMvcTest.FixedClinicClock.class})
class SecurityConfigMockMvcTest {
    private static final LocalDate CLINIC_TODAY = LocalDate.of(2026, 12, 13);

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private ClinicUserDetailsService clinicUserDetailsService;
    @MockBean
    private LoginAttemptService loginAttemptService;
    @MockBean
    private UserService userService;
    @MockBean
    private AppointmentService appointmentService;
    @MockBean
    private DoctorService doctorService;
    @MockBean
    private DoctorAccountService doctorAccountService;
    @MockBean
    private MedicalRecordService medicalRecordService;
    @MockBean
    private NotificationService notificationService;
    @MockBean
    private TransactionService transactionService;
    @MockBean
    private DeepSeekChatService deepSeekChatService;
    @MockBean
    private ClinicOfferingService clinicOfferingService;
    @MockBean
    private PaymentOrderService paymentOrderService;
    @MockBean
    private AppointmentBookingService appointmentBookingService;
    @MockBean
    private BookableSlotService bookableSlotService;
    @MockBean
    private MedicineService medicineService;
    @MockBean
    private QueueService queueService;

    @BeforeEach
    void setUpControllerData() {
        lenient().when(userService.findByEmail(anyString()))
                .thenAnswer(invocation -> Optional.of(userFor(invocation.getArgument(0))));
        lenient().when(userService.findAll()).thenReturn(List.of());
        lenient().when(appointmentService.findAll()).thenReturn(List.of());
        lenient().when(appointmentService.findByStatus(any())).thenReturn(List.of());
        lenient().when(appointmentService.findByPatientId(anyInt())).thenReturn(List.of());
        lenient().when(appointmentService.findByDoctorId(anyInt())).thenReturn(List.of());
        lenient().when(doctorService.findAll()).thenReturn(List.of());
        lenient().when(doctorService.findByUserId(anyInt()))
                .thenReturn(Optional.of(Doctor.builder().id(20).name("Test Doctor")
                        .specialization(Specialization.GENERAL).active(true).build()));
        lenient().when(medicineService.findAll()).thenReturn(List.of());
        lenient().when(medicineService.findLowStock(10)).thenReturn(List.of());
        lenient().when(notificationService.countUnread(anyInt())).thenReturn(0);
    }

    @org.junit.jupiter.api.Test
    void doctorDashboardAndAppointmentsUseClinicToday() throws Exception {
        Appointment yesterday = Appointment.builder().id(1).date(CLINIC_TODAY.minusDays(1))
                .status(AppointmentStatus.CONFIRMED).build();
        Appointment todayConfirmed = Appointment.builder().id(2).date(CLINIC_TODAY)
                .status(AppointmentStatus.CONFIRMED).build();
        Appointment tomorrow = Appointment.builder().id(3).date(CLINIC_TODAY.plusDays(1))
                .status(AppointmentStatus.CONFIRMED).build();
        when(appointmentService.findByDoctorId(20)).thenReturn(List.of(yesterday, todayConfirmed, tomorrow));

        mockMvc.perform(get("/doctor/dashboard").with(user("doctor@example.com").roles("DOCTOR")))
                .andExpect(status().isOk())
                .andExpect(model().attribute("todaysAppointments", List.of(todayConfirmed)));

        mockMvc.perform(get("/doctor/appointments").with(user("doctor@example.com").roles("DOCTOR")))
                .andExpect(status().isOk())
                .andExpect(model().attribute("queryDate", CLINIC_TODAY))
                .andExpect(model().attribute("appointments", List.of(todayConfirmed)));
    }

    @org.junit.jupiter.api.Test
    void receptionistDefaultAppointmentDateUsesClinicToday() throws Exception {
        mockMvc.perform(get("/receptionist/appointments")
                        .with(user("receptionist@example.com").roles("RECEPTIONIST")))
                .andExpect(status().isOk())
                .andExpect(model().attribute("queryDate", CLINIC_TODAY));
    }

    @org.junit.jupiter.api.Test
    void patientUpcomingFilterUsesClinicToday() throws Exception {
        when(appointmentService.findByPatientId(3)).thenReturn(List.of(
                Appointment.builder().id(1).date(CLINIC_TODAY.minusDays(1))
                        .status(AppointmentStatus.CONFIRMED).build(),
                Appointment.builder().id(2).date(CLINIC_TODAY)
                        .status(AppointmentStatus.CONFIRMED).build(),
                Appointment.builder().id(3).date(CLINIC_TODAY.plusDays(1))
                        .status(AppointmentStatus.CONFIRMED).build()));

        mockMvc.perform(get("/patient/dashboard").with(user("patient@example.com").roles("PATIENT")))
                .andExpect(status().isOk())
                .andExpect(model().attribute("upcomingCount", 2L));
    }

    @org.junit.jupiter.api.Test
    void anonymousPatientDashboardRedirectsToLogin() throws Exception {
        mockMvc.perform(get("/patient/dashboard"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
    }

    @ParameterizedTest(name = "{0} can open its dashboard")
    @MethodSource("roleDashboards")
    void eachRoleCanOpenItsOwnDashboard(String username, String role, String path, String viewName) throws Exception {
        mockMvc.perform(get(path).with(user(username).roles(role)))
                .andExpect(status().isOk())
                .andExpect(view().name(viewName));
    }

    static Stream<Arguments> roleDashboards() {
        return Stream.of(
                Arguments.of("admin@example.com", "ADMIN", "/admin/dashboard", "admin/dashboard"),
                Arguments.of("receptionist@example.com", "RECEPTIONIST", "/receptionist/dashboard", "receptionist/dashboard"),
                Arguments.of("doctor@example.com", "DOCTOR", "/doctor/dashboard", "doctor/dashboard"),
                Arguments.of("patient@example.com", "PATIENT", "/patient/dashboard", "patient/dashboard")
        );
    }

    @ParameterizedTest(name = "PATIENT is denied {0}")
    @MethodSource("patientForbiddenPaths")
    void patientIsDeniedStaffDashboards(String path) throws Exception {
        mockMvc.perform(get(path).with(user("patient@example.com").roles("PATIENT")))
                .andExpect(status().isForbidden());
    }

    static Stream<Arguments> patientForbiddenPaths() {
        return Stream.of(
                Arguments.of("/admin/dashboard"),
                Arguments.of("/doctor/dashboard"),
                Arguments.of("/receptionist/dashboard")
        );
    }

    @ParameterizedTest(name = "DOCTOR is denied {0}")
    @MethodSource("doctorForbiddenPaths")
    void doctorIsDeniedAdminAndPatientPaths(String path) throws Exception {
        mockMvc.perform(get(path).with(user("doctor@example.com").roles("DOCTOR")))
                .andExpect(status().isForbidden());
    }

    static Stream<Arguments> doctorForbiddenPaths() {
        return Stream.of(
                Arguments.of("/admin/dashboard"),
                Arguments.of("/admin/users"),
                Arguments.of("/patient/dashboard"),
                Arguments.of("/patient/appointments")
        );
    }

    @org.junit.jupiter.api.Test
    void normalFormPostWithoutCsrfIsRejected() throws Exception {
        mockMvc.perform(post("/admin/users/1/delete")
                        .with(user("admin@example.com").roles("ADMIN")))
                .andExpect(status().isForbidden());

        verify(userService, never()).deleteById(1);
    }

    @org.junit.jupiter.api.Test
    void midtransNotificationPostIsNotRejectedByCsrf() throws Exception {
        doThrow(new SecurityException("invalid signature"))
                .when(paymentOrderService).handleNotification(any(PaymentOrderService.MidtransNotification.class));

        mockMvc.perform(post("/api/midtrans/notifications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());

        verify(paymentOrderService).handleNotification(any(PaymentOrderService.MidtransNotification.class));
    }

    @org.junit.jupiter.api.Test
    void transactionRefreshOwnershipFailureReachesForbiddenHandler() throws Exception {
        when(userService.findByEmail("patient@example.com"))
                .thenReturn(Optional.of(User.builder().id(4).email("patient@example.com").role(Role.PATIENT).build()));
        doThrow(new SecurityException("payment order belongs to another patient"))
                .when(paymentOrderService).refreshStatus(77, 4);

        mockMvc.perform(get("/patient/transactions")
                        .param("payment", "77")
                        .with(user("patient@example.com").roles("PATIENT")))
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"));
    }

    @org.junit.jupiter.api.Test
    void patientCancellingAnotherPatientsAppointmentGetsForbiddenView() throws Exception {
        when(appointmentService.findById(42))
                .thenReturn(Optional.of(Appointment.builder().id(42).patientId(2)
                        .status(AppointmentStatus.PENDING).build()));

        mockMvc.perform(post("/patient/appointments/42/cancel")
                        .with(user(clinicPrincipal("patient@example.com", 3, Role.PATIENT)))
                        .with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"));
    }

    @org.junit.jupiter.api.Test
    void patientPayingAnotherPatientsOrderGetsForbiddenView() throws Exception {
        when(paymentOrderService.findOrderIfPresent(77)).thenReturn(Optional.of(
                PaymentOrder.builder().id(77).patientId(99).build()));

        mockMvc.perform(post("/patient/payments/77/checkout")
                        .with(user(clinicPrincipal("patient@example.com", 3, Role.PATIENT)))
                        .with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"));

        verify(paymentOrderService, never()).checkoutUrl(77, 3);
    }

    @org.junit.jupiter.api.Test
    void unknownPaymentOrderStillGetsNotFoundView() throws Exception {
        when(paymentOrderService.findOrderIfPresent(404)).thenReturn(Optional.empty());
        doThrow(new ResponseStatusException(HttpStatus.NOT_FOUND))
                .when(paymentOrderService).checkoutUrl(404, 3);

        mockMvc.perform(post("/patient/payments/404/checkout")
                        .with(user(clinicPrincipal("patient@example.com", 3, Role.PATIENT)))
                        .with(csrf()))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
    }

    @org.junit.jupiter.api.Test
    void doctorOpeningAnotherDoctorsAppointmentGetsForbiddenView() throws Exception {
        when(doctorService.findByUserId(3))
                .thenReturn(Optional.of(Doctor.builder().id(20).specialization(Specialization.GENERAL).build()));
        when(userService.findByEmail("doctor@example.com"))
                .thenReturn(Optional.of(User.builder().id(3).email("doctor@example.com").role(Role.DOCTOR).build()));
        when(appointmentService.findById(77))
                .thenReturn(Optional.of(Appointment.builder().id(77).doctorId(21).build()));

        mockMvc.perform(get("/doctor/appointments/77/record")
                        .with(user(clinicPrincipal("doctor@example.com", 3, Role.DOCTOR))))
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"));
    }

    @org.junit.jupiter.api.Test
    void doctorSavingRecordForAnotherDoctorsAppointmentGetsForbiddenView() throws Exception {
        prepareDoctorRecordAppointment(Appointment.builder().id(77).doctorId(21)
                .status(AppointmentStatus.CONFIRMED).build());

        mockMvc.perform(post("/doctor/appointments/77/record")
                        .with(user(clinicPrincipal("doctor@example.com", 3, Role.DOCTOR)))
                        .with(csrf())
                        .param("complaint", "Headache")
                        .param("diagnosis", "Rest"))
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"));
    }

    @org.junit.jupiter.api.Test
    void unexpectedRecordSaveFailureShowsGenericMessage() throws Exception {
        prepareDoctorRecordAppointment(Appointment.builder().id(77).doctorId(20)
                .status(AppointmentStatus.CONFIRMED).build());
        doThrow(new RuntimeException("unexpected private detail"))
                .when(medicalRecordService).saveConsultation(any(), anyList());

        mockMvc.perform(post("/doctor/appointments/77/record")
                        .with(user(clinicPrincipal("doctor@example.com", 3, Role.DOCTOR)))
                        .with(csrf())
                        .param("complaint", "Headache")
                        .param("diagnosis", "Rest"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("errorMsg", FlashMessages.GENERIC_FALLBACK));
    }

    @org.junit.jupiter.api.Test
    void numberFormatFailureWhileSavingRecordShowsNumberMessage() throws Exception {
        prepareDoctorRecordAppointment(Appointment.builder().id(77).doctorId(20)
                .status(AppointmentStatus.CONFIRMED).build());

        mockMvc.perform(post("/doctor/appointments/77/record")
                        .with(user(clinicPrincipal("doctor@example.com", 3, Role.DOCTOR)))
                        .with(csrf())
                        .param("complaint", "Headache")
                        .param("diagnosis", "Rest")
                        .param("medicineIds", "91")
                        .param("quantities", "not-a-number")
                        .param("dosageInstructions", "Once daily"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("errorMsg", "Please enter a valid number."));
    }

    @org.junit.jupiter.api.Test
    void userFacingRecordSaveStateMessageIsPreserved() throws Exception {
        prepareDoctorRecordAppointment(Appointment.builder().id(77).doctorId(20)
                .status(AppointmentStatus.PENDING).build());

        mockMvc.perform(post("/doctor/appointments/77/record")
                        .with(user(clinicPrincipal("doctor@example.com", 3, Role.DOCTOR)))
                        .with(csrf())
                        .param("complaint", "Headache")
                        .param("diagnosis", "Rest"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("errorMsg",
                        "The appointment has not been paid or has already been completed."));
    }

    @org.junit.jupiter.api.Test
    void unknownAppointmentOnDoctorRecordPageGetsNotFoundView() throws Exception {
        when(appointmentService.findById(404)).thenReturn(Optional.empty());

        mockMvc.perform(get("/doctor/appointments/404/record")
                        .with(user(clinicPrincipal("doctor@example.com", 3, Role.DOCTOR))))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
    }

    @org.junit.jupiter.api.Test
    void savingRecordForUnknownAppointmentGetsNotFoundView() throws Exception {
        when(appointmentService.findById(404)).thenReturn(Optional.empty());

        mockMvc.perform(post("/doctor/appointments/404/record")
                        .with(user(clinicPrincipal("doctor@example.com", 3, Role.DOCTOR)))
                        .with(csrf())
                        .param("complaint", "Headache")
                        .param("diagnosis", "Rest"))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
    }

    @org.junit.jupiter.api.Test
    void cancellingUnknownPatientAppointmentGetsNotFoundView() throws Exception {
        when(appointmentService.findById(404)).thenReturn(Optional.empty());

        mockMvc.perform(post("/patient/appointments/404/cancel")
                        .with(user(clinicPrincipal("patient@example.com", 3, Role.PATIENT)))
                        .with(csrf()))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
    }

    @org.junit.jupiter.api.Test
    void receptionistCancellingUnknownAppointmentGetsNotFoundView() throws Exception {
        when(appointmentService.findById(404)).thenReturn(Optional.empty());

        mockMvc.perform(post("/receptionist/appointments/404/cancel")
                        .with(user(clinicPrincipal("receptionist@example.com", 2, Role.RECEPTIONIST)))
                        .with(csrf()))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
    }

    @org.junit.jupiter.api.Test
    void unexpectedUserCreationFailureShowsGenericMessage() throws Exception {
        doThrow(new IllegalStateException("private database detail"))
                .when(userService).register("New User", "new@example.com", "password123", "PATIENT");

        mockMvc.perform(post("/admin/users/create")
                        .with(user(clinicPrincipal("admin@example.com", 1, Role.ADMIN)))
                        .with(csrf())
                        .param("name", "New User")
                        .param("email", "new@example.com")
                        .param("password", "password123")
                        .param("role", "PATIENT"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("errorMsg", "Something went wrong. Please try again."));
    }

    @org.junit.jupiter.api.Test
    void unexpectedDoctorCreationFailureShowsGenericMessage() throws Exception {
        doThrow(new IllegalStateException("private doctor database detail"))
                .when(doctorAccountService).createDoctorAccount(
                        "New Doctor", "doctor.new@example.com", "password123", Specialization.GENERAL);

        mockMvc.perform(post("/admin/doctors/create")
                        .with(user(clinicPrincipal("admin@example.com", 1, Role.ADMIN)))
                        .with(csrf())
                        .param("name", "New Doctor")
                        .param("email", "doctor.new@example.com")
                        .param("password", "password123")
                        .param("specialization", "GENERAL"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("errorMsg", "Something went wrong. Please try again."));
    }

    private User userFor(String email) {
        Role role = email.startsWith("admin") ? Role.ADMIN
                : email.startsWith("receptionist") ? Role.RECEPTIONIST
                : email.startsWith("doctor") ? Role.DOCTOR : Role.PATIENT;
        return User.builder().id(role.ordinal() + 1).name("Test User").email(email).role(role).build();
    }

    private ClinicPrincipal clinicPrincipal(String email, int id, Role role) {
        return new ClinicPrincipal(id, email, "unused", List.of(() -> "ROLE_" + role.name()));
    }

    private void prepareDoctorRecordAppointment(Appointment appointment) {
        when(userService.findByEmail("doctor@example.com"))
                .thenReturn(Optional.of(User.builder().id(3).email("doctor@example.com").role(Role.DOCTOR).build()));
        when(doctorService.findByUserId(3))
                .thenReturn(Optional.of(Doctor.builder().id(20).specialization(Specialization.GENERAL).build()));
        when(appointmentService.findById(77)).thenReturn(Optional.of(appointment));
        when(medicalRecordService.findByAppointmentId(77)).thenReturn(Optional.empty());
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedClinicClock {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(Instant.parse("2026-12-12T17:30:00Z"), ZoneOffset.UTC);
        }
    }
}
