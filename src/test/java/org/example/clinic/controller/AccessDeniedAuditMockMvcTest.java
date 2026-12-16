package org.example.clinic.controller;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.example.clinic.config.SecurityConfig;
import org.example.clinic.config.ClinicTime;
import org.example.clinic.entity.Appointment;
import org.example.clinic.security.AccessDeniedAuditLogger;
import org.example.clinic.security.AccessPolicy;
import org.example.clinic.security.ClinicPrincipal;
import org.example.clinic.service.AppointmentBookingService;
import org.example.clinic.service.AppointmentService;
import org.example.clinic.service.BookableSlotService;
import org.example.clinic.service.RescheduleOfferService;
import org.example.clinic.service.ForcedRescheduleService;
import org.example.clinic.service.ClinicOfferingService;
import org.example.clinic.service.ClinicUserDetailsService;
import org.example.clinic.service.DoctorService;
import org.example.clinic.service.DeepSeekChatService;
import org.example.clinic.service.LoginAttemptService;
import org.example.clinic.service.MedicalRecordService;
import org.example.clinic.service.NotificationService;
import org.example.clinic.service.PaymentOrderService;
import org.example.clinic.service.TransactionService;
import org.example.clinic.service.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PatientController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class, AccessDeniedAuditLogger.class, AccessPolicy.class})
class AccessDeniedAuditMockMvcTest {
    @Autowired private MockMvc mockMvc;
    @MockBean private ClinicUserDetailsService clinicUserDetailsService;
    @MockBean private LoginAttemptService loginAttemptService;
    @MockBean private ClinicTime clinicTime;
    @MockBean private UserService userService;
    @MockBean private AppointmentService appointmentService;
    @MockBean private org.example.clinic.service.AppointmentChangeService appointmentChangeService;
    @MockBean private DoctorService doctorService;
    @MockBean private MedicalRecordService medicalRecordService;
    @MockBean private NotificationService notificationService;
    @MockBean private TransactionService transactionService;
    @MockBean private PaymentOrderService paymentOrderService;
    @MockBean private AppointmentBookingService appointmentBookingService;
    @MockBean private BookableSlotService bookableSlotService;
    @MockBean private RescheduleOfferService rescheduleOfferService;
    @MockBean private ForcedRescheduleService forcedRescheduleService;
    @MockBean private ClinicOfferingService clinicOfferingService;
    @MockBean private DeepSeekChatService deepSeekChatService;

    private Logger logger;
    private ListAppender<ILoggingEvent> appender;

    @BeforeEach
    void attachAuditAppender() {
        logger = (Logger) LoggerFactory.getLogger(AccessDeniedAuditLogger.class);
        appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void detachAuditAppender() {
        logger.detachAppender(appender);
    }

    @Test
    void methodDenialWritesExactlyOneWarnWithoutEmailOrRequestBody() throws Exception {
        when(appointmentService.findById(42)).thenReturn(Optional.of(
                Appointment.builder().id(42).patientId(88).build()));
        String email = "private-patient@example.invalid";
        String body = "private-request-body";

        mockMvc.perform(post("/patient/appointments/42/cancel")
                        .with(user(principal(77, "PATIENT")))
                        .with(csrf())
                        .contentType("application/x-www-form-urlencoded")
                        .content("note=" + body))
                .andExpect(status().isForbidden());

        assertThat(appender.list).hasSize(1);
        ILoggingEvent event = appender.list.getFirst();
        assertThat(event.getLevel()).isEqualTo(Level.WARN);
        assertThat(event.getFormattedMessage())
                .contains("userId=77", "role=PATIENT", "method=POST", "/patient/appointments/42/cancel",
                        "APPOINTMENT_CANCEL_OWN", "access.canCancelAppointment")
                .doesNotContain(email, body);
    }

    @Test
    void urlRoleDenialWritesExactlyOneWarnAndKeepsThe403Page() throws Exception {
        mockMvc.perform(get("/admin/dashboard").with(user(principal(77, "PATIENT"))))
                .andExpect(status().isForbidden());

        assertThat(appender.list).hasSize(1);
        assertThat(appender.list.getFirst().getFormattedMessage())
                .contains("userId=77", "role=PATIENT", "method=GET", "/admin/dashboard", "URL_ROLE_ADMIN");
    }

    private ClinicPrincipal principal(int id, String role) {
        return new ClinicPrincipal(id, "private-patient@example.invalid", "unused",
                List.of(new SimpleGrantedAuthority("ROLE_" + role)));
    }
}
