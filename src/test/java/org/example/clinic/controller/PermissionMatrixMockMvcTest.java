package org.example.clinic.controller;

import org.example.clinic.config.ClinicTime;
import org.example.clinic.config.SecurityConfig;
import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.AppointmentStatus;
import org.example.clinic.entity.AppointmentType;
import org.example.clinic.entity.ClinicOffering;
import org.example.clinic.entity.Doctor;
import org.example.clinic.entity.PaymentOrder;
import org.example.clinic.entity.Role;
import org.example.clinic.entity.Specialization;
import org.example.clinic.entity.User;
import org.example.clinic.security.AccessDeniedAuditLogger;
import org.example.clinic.security.AccessPolicy;
import org.example.clinic.security.ClinicPrincipal;
import org.example.clinic.service.AppointmentBookingService;
import org.example.clinic.service.AppointmentChangeService;
import org.example.clinic.service.AppointmentService;
import org.example.clinic.service.BookableSlotService;
import org.example.clinic.service.ChatRateLimitService;
import org.example.clinic.service.ClinicOfferingService;
import org.example.clinic.service.ClinicUserDetailsService;
import org.example.clinic.service.DeepSeekChatService;
import org.example.clinic.service.DoctorAccountService;
import org.example.clinic.service.DoctorService;
import org.example.clinic.service.LoginAttemptService;
import org.example.clinic.service.MedicalRecordService;
import org.example.clinic.service.MedicineService;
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
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@WebMvcTest(controllers = {
        AdminController.class,
        PaymentCallbackAuditController.class,
        ClinicOfferingController.class,
        DoctorController.class,
        PatientController.class,
        PatientChatController.class,
        ReceptionistController.class
})
@Import({SecurityConfig.class, GlobalExceptionHandler.class, PatientChatExceptionHandler.class,
        AccessDeniedAuditLogger.class, AccessPolicy.class})
class PermissionMatrixMockMvcTest {
    private static final int APPOINTMENT_ID = 1;
    private static final int DOCTOR_ID = 40;
    private static final int PATIENT_ID = Role.PATIENT.ordinal() + 1;
    private static final int ORDER_ID = 1;
    private static final LocalDate BOOKING_DATE = LocalDate.of(2035, 4, 5);

    // Endpoint, required permission/policy, and the only role granted access.
    private static final List<EndpointCase> MATRIX = List.of(
            endpoint("admin user create", "/admin/users/create", "USER_MANAGE", Role.ADMIN,
                    fields("name", "New User", "email", "new@example.test", "password", "password123", "role", "PATIENT")),
            endpoint("admin user delete", "/admin/users/1/delete", "USER_MANAGE", Role.ADMIN, Map.of()),
            endpoint("admin doctor create", "/admin/doctors/create", "DOCTOR_MANAGE", Role.ADMIN,
                    fields("name", "New Doctor", "email", "doctor.new@example.test", "password", "password123", "specialization", "GENERAL")),
            endpoint("admin doctor toggle", "/admin/doctors/1/toggle", "DOCTOR_MANAGE", Role.ADMIN, Map.of()),
            endpoint("admin doctor delete", "/admin/doctors/1/delete", "DOCTOR_MANAGE", Role.ADMIN, Map.of()),
            endpoint("admin schedule create", "/admin/doctors/1/schedules/create", "SCHEDULE_MANAGE", Role.ADMIN,
                    fields("dayOfWeek", "MONDAY", "startTime", "09:00", "endTime", "10:00", "quota", "10")),
            endpoint("admin schedule quota", "/admin/doctors/1/schedules/1/quota", "SCHEDULE_MANAGE", Role.ADMIN, fields("quota", "10")),
            endpoint("admin schedule edit", "/admin/doctors/1/schedules/1/edit", "SCHEDULE_MANAGE", Role.ADMIN,
                    fields("dayOfWeek", "MONDAY", "startTime", "08:00", "endTime", "12:00")),
            endpoint("admin schedule copy", "/admin/doctors/1/schedules/copy", "SCHEDULE_MANAGE", Role.ADMIN,
                    fields("sourceDay", "MONDAY", "destinationDays", "TUESDAY")),
            endpoint("admin schedule delete", "/admin/doctors/1/schedules/1/delete", "SCHEDULE_MANAGE", Role.ADMIN, Map.of()),
            endpoint("admin time off page", "/admin/doctors/1/time-off", "TIME_OFF_MANAGE", Role.ADMIN, Map.of(), "GET"),
            endpoint("admin time off create", "/admin/doctors/1/time-off/create", "TIME_OFF_MANAGE", Role.ADMIN,
                    fields("date_from", "2035-04-05", "date_to", "2035-04-05", "reason", "Training")),
            endpoint("admin time off delete", "/admin/doctors/1/time-off/1/delete", "TIME_OFF_MANAGE", Role.ADMIN, Map.of()),
            endpoint("admin medicine create", "/admin/medicines/create", "MEDICINE_MANAGE", Role.ADMIN,
                    fields("name", "Test medicine", "unit", "tablet", "price", "1000", "stock", "10")),
            endpoint("admin medicine delete", "/admin/medicines/1/delete", "MEDICINE_MANAGE", Role.ADMIN, Map.of()),
            endpoint("admin medicine stock", "/admin/medicines/1/stock", "MEDICINE_MANAGE", Role.ADMIN, fields("stock", "10")),
            endpoint("admin service create", "/admin/services/new", "SERVICE_MANAGE", Role.ADMIN,
                    fields("code", "TEST-SVC", "name", "Test service", "type", "SPECIALIST", "specialization", "GENERAL", "price", "1000")),
            endpoint("admin service edit", "/admin/services/1/edit", "SERVICE_MANAGE", Role.ADMIN,
                    fields("code", "TEST-SVC", "name", "Test service", "type", "SPECIALIST", "specialization", "GENERAL", "price", "1000")),
            endpoint("admin service price", "/admin/services/1/price", "SERVICE_PRICE_EDIT", Role.ADMIN, fields("price", "2000")),
            endpoint("admin service toggle", "/admin/services/1/toggle", "SERVICE_MANAGE", Role.ADMIN, fields("active", "true")),
            endpoint("admin payment callback audit", "/admin/payment-callbacks", "PAYMENT_AUDIT_VIEW", Role.ADMIN, Map.of(), "GET"),
            endpoint("admin doctor schedules page", "/admin/doctors/1/schedules", "SCHEDULE_MANAGE", Role.ADMIN, Map.of(), "GET"),
            endpoint("admin service edit page", "/admin/services/1/edit", "SERVICE_MANAGE", Role.ADMIN, Map.of(), "GET"),
            endpoint("reception doctor appointments page", "/receptionist/appointments/doctor/1", "APPOINTMENT_CANCEL_ANY", Role.RECEPTIONIST, Map.of(), "GET"),
            endpoint("reception appointment cancel", "/receptionist/appointments/1/cancel", "APPOINTMENT_CANCEL_ANY + access.canCancelAppointment", Role.RECEPTIONIST, Map.of()),
            endpoint("reception refund done", "/receptionist/transactions/1/refund-done", "REFUND_PROCESS + access.canProcessRefund", Role.RECEPTIONIST, Map.of()),
            endpoint("reception queue call", "/receptionist/queue/1/call", "QUEUE_MANAGE", Role.RECEPTIONIST, Map.of()),
            endpoint("reception queue done", "/receptionist/queue/1/done", "QUEUE_MANAGE", Role.RECEPTIONIST, Map.of()),
            endpoint("reception prescription invoice", "/receptionist/prescriptions/1/invoice", "PRESCRIPTION_PROCESS", Role.RECEPTIONIST, Map.of()),
            endpoint("reception prescription handover", "/receptionist/prescriptions/1/handover", "PRESCRIPTION_PROCESS", Role.RECEPTIONIST, Map.of()),
            endpoint("reception prescription cash", "/receptionist/prescriptions/1/cash", "PRESCRIPTION_PROCESS", Role.RECEPTIONIST, Map.of()),
            endpoint("reception profile update", "/receptionist/profile", "PROFILE_EDIT_OWN", Role.RECEPTIONIST, profileFields("receptionist@example.invalid")),
            endpoint("doctor record page", "/doctor/appointments/1/record", "RECORD_WRITE_ASSIGNED + access.canAccessRecord", Role.DOCTOR, Map.of(), "GET"),
            endpoint("doctor record save", "/doctor/appointments/1/record", "RECORD_WRITE_ASSIGNED + access.canAccessRecord", Role.DOCTOR,
                    fields("complaint", "Headache", "diagnosis", "Rest")),
            endpoint("doctor profile update", "/doctor/profile", "PROFILE_EDIT_OWN", Role.DOCTOR, profileFields("doctor@example.invalid")),
            endpoint("patient booking", "/patient/appointments/book", "APPOINTMENT_BOOK", Role.PATIENT,
                    fields("offeringId", "1", "slot", "22|2035-04-05")),
            endpoint("patient appointment cancel", "/patient/appointments/1/cancel", "APPOINTMENT_CANCEL_OWN + access.canCancelAppointment", Role.PATIENT, Map.of()),
            endpoint("patient appointment reschedule page", "/patient/appointments/1/reschedule", "APPOINTMENT_RESCHEDULE_OWN + access.canRescheduleAppointment", Role.PATIENT, Map.of(), "GET"),
            endpoint("patient appointment reschedule", "/patient/appointments/1/reschedule", "APPOINTMENT_RESCHEDULE_OWN + access.canRescheduleAppointment", Role.PATIENT,
                    fields("slot", "22|2035-04-05")),
            endpoint("patient reschedule offer accept", "/patient/appointments/1/reschedule/offers/2/accept",
                    "APPOINTMENT_RESCHEDULE_OWN + access.canAcceptOffer", Role.PATIENT, Map.of()),
            endpoint("patient payment checkout", "/patient/payments/1/checkout", "PAYMENT_OWN + access.canPayOrder", Role.PATIENT, Map.of()),
            endpoint("patient payment refresh", "/patient/payments/1/refresh", "PAYMENT_OWN + access.canPayOrder", Role.PATIENT, Map.of()),
            endpoint("patient assistant", "/patient/api/chat", "ASSISTANT_USE", Role.PATIENT, Map.of(), "JSON"),
            endpoint("patient profile update", "/patient/profile", "PROFILE_EDIT_OWN", Role.PATIENT, profileFields("patient@example.invalid"))
    );

    @Autowired
    private MockMvc mockMvc;
    @MockBean private ClinicUserDetailsService clinicUserDetailsService;
    @MockBean private LoginAttemptService loginAttemptService;
    @MockBean private UserService userService;
    @MockBean private DoctorService doctorService;
    @MockBean private DoctorAccountService doctorAccountService;
    @MockBean private MedicineService medicineService;
    @MockBean private AppointmentService appointmentService;
    @MockBean private NotificationService notificationService;
    @MockBean private ClinicOfferingService clinicOfferingService;
    @MockBean private AppointmentBookingService appointmentBookingService;
    @MockBean private AppointmentChangeService appointmentChangeService;
    @MockBean private BookableSlotService bookableSlotService;
    @MockBean private MedicalRecordService medicalRecordService;
    @MockBean private PaymentOrderService paymentOrderService;
    @MockBean private org.example.clinic.service.PaymentCallbackQueryService paymentCallbackQueryService;
    @MockBean private TransactionService transactionService;
    @MockBean private QueueService queueService;
    @MockBean private DeepSeekChatService deepSeekChatService;
    @MockBean private ChatRateLimitService chatRateLimitService;
    @MockBean private ClinicTime clinicTime;
    @MockBean private org.example.clinic.service.RescheduleOfferService rescheduleOfferService;
    @MockBean private org.example.clinic.service.ForcedRescheduleService forcedRescheduleService;
    @MockBean private org.example.clinic.service.DoctorTimeOffService doctorTimeOffService;

    @BeforeEach
    void allowMappedActionsToComplete() {
        lenient().when(userService.findByEmail(anyString())).thenAnswer(invocation -> {
            String email = invocation.getArgument(0);
            Role role = roleFromEmail(email);
            return Optional.of(User.builder().id(role.ordinal() + 1).name("Test User")
                    .email(email).role(role).build());
        });
        lenient().when(appointmentService.findById(APPOINTMENT_ID)).thenReturn(Optional.of(Appointment.builder()
                .id(APPOINTMENT_ID).patientId(PATIENT_ID).doctorId(DOCTOR_ID)
                .status(AppointmentStatus.PENDING).build()));
        lenient().when(doctorService.findById(DOCTOR_ID)).thenReturn(Optional.of(
                Doctor.builder().id(DOCTOR_ID).name("Test Doctor").active(true).specialization(Specialization.GENERAL).build()));
        lenient().when(doctorService.findById(1)).thenReturn(Optional.of(
                Doctor.builder().id(1).name("Test Doctor").active(true).specialization(Specialization.GENERAL).build()));
        lenient().when(doctorTimeOffService.findByDoctorId(1)).thenReturn(List.of());
        lenient().when(doctorTimeOffService.findByDoctorId(DOCTOR_ID)).thenReturn(List.of());
        lenient().when(doctorTimeOffService.create(anyInt(), any(), any(), anyString())).thenReturn(List.of());
        lenient().when(rescheduleOfferService.belongsToPatient(anyInt(), anyInt())).thenReturn(true);
        lenient().when(rescheduleOfferService.accept(anyInt(), anyInt(), any()))
                .thenReturn(org.example.clinic.service.OfferAcceptanceResult.ACCEPTED);
        lenient().when(doctorService.findByUserId(Role.DOCTOR.ordinal() + 1))
                .thenReturn(Optional.of(Doctor.builder().id(DOCTOR_ID).active(true).build()));
        lenient().when(clinicOfferingService.findById(1)).thenReturn(Optional.of(offering()));
        lenient().when(paymentOrderService.findOrderIfPresent(ORDER_ID)).thenReturn(Optional.of(
                PaymentOrder.builder().id(ORDER_ID).patientId(PATIENT_ID).build()));
        lenient().when(paymentOrderService.isConfigured()).thenReturn(true);
        lenient().when(paymentCallbackQueryService.findLatest()).thenReturn(List.of());
        lenient().when(paymentOrderService.checkoutUrl(ORDER_ID, PATIENT_ID)).thenReturn("https://checkout.example.invalid");
        lenient().when(appointmentBookingService.book(any(Appointment.class), eq(22), eq(BOOKING_DATE)))
                .thenReturn(PaymentOrder.builder().id(ORDER_ID).build());
        lenient().when(chatRateLimitService.acquire(PATIENT_ID)).thenReturn(new ChatRateLimitService.Decision(true, 0));
        lenient().when(deepSeekChatService.reply(anyString(), anyList()))
                .thenReturn(new org.example.clinic.service.AssistantAnswer("General guidance.", "INFO", null));
    }

    @ParameterizedTest(name = "{0} as {1}")
    @MethodSource("roleMatrix")
    void roleAndAnonymousAccessMatchesThePermissionMatrix(String endpointName, String principalRole,
                                                           String method, String path, Map<String, String> params,
                                                           String payloadType, boolean allowed) throws Exception {
        MockHttpServletRequestBuilder request = "GET".equals(method) ? get(path) : post(path).with(csrf());
        if (params != null) params.forEach(request::param);
        if ("JSON".equals(payloadType)) {
            request.contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"hello\",\"history\":[]}");
        }
        if (!"ANONYMOUS".equals(principalRole)) {
            Role role = Role.valueOf(principalRole);
            request.with(user(principal(role)));
        }

        MvcResult result = mockMvc.perform(request).andReturn();
        int status = result.getResponse().getStatus();
        if ("ANONYMOUS".equals(principalRole)) {
            assertThat(status).as(endpointName).isBetween(300, 399);
            assertThat(result.getResponse().getRedirectedUrl()).as(endpointName).contains("/login");
        } else if (allowed) {
            assertThat(status).as(endpointName).isBetween(200, 399).isNotEqualTo(403);
            if (result.getResponse().getRedirectedUrl() != null) {
                assertThat(result.getResponse().getRedirectedUrl()).as(endpointName).doesNotContain("/login");
            }
        } else {
            assertThat(status).as(endpointName).isEqualTo(403);
        }
    }

    static Stream<Arguments> roleMatrix() {
        return MATRIX.stream().flatMap(endpoint -> Stream.concat(
                Arrays.stream(Role.values()).map(role -> Arguments.of(endpoint.name(), role.name(), endpoint.method(),
                        endpoint.path(), endpoint.params(), endpoint.payloadType(), endpoint.allowedRole() == role)),
                Stream.of(Arguments.of(endpoint.name(), "ANONYMOUS", endpoint.method(), endpoint.path(),
                        endpoint.params(), endpoint.payloadType(), false))));
    }

    private ClinicPrincipal principal(Role role) {
        String email = role.name().toLowerCase() + "@example.invalid";
        return new ClinicPrincipal(role.ordinal() + 1, email, "unused", List.of(() -> "ROLE_" + role.name()));
    }

    private ClinicOffering offering() {
        return ClinicOffering.builder().id(1).code("TEST-SVC").name("Test service")
                .type(AppointmentType.SPECIALIST).specialization(Specialization.GENERAL)
                .price(new BigDecimal("1000")).active(true).build();
    }

    private static Role roleFromEmail(String email) {
        for (Role role : Role.values()) {
            if (email.startsWith(role.name().toLowerCase())) return role;
        }
        return Role.PATIENT;
    }

    private static Map<String, String> profileFields(String email) {
        return fields("name", "Test Name", "email", email);
    }

    private static Map<String, String> fields(String... keyValues) {
        java.util.LinkedHashMap<String, String> values = new java.util.LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) values.put(keyValues[i], keyValues[i + 1]);
        return Map.copyOf(values);
    }

    private static EndpointCase endpoint(String name, String path, String permission, Role allowedRole,
                                         Map<String, String> params) {
        return endpoint(name, path, permission, allowedRole, params, "POST");
    }

    private static EndpointCase endpoint(String name, String path, String permission, Role allowedRole,
                                         Map<String, String> params, String method) {
        return new EndpointCase(name + " [" + permission + "]", path, permission, allowedRole,
                params, "GET".equals(method) ? "GET" : "POST", "JSON".equals(method) ? "JSON" : "FORM");
    }

    private record EndpointCase(String name, String path, String permission, Role allowedRole,
                                Map<String, String> params, String method, String payloadType) {}
}
