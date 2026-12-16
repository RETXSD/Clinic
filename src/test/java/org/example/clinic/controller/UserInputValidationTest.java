package org.example.clinic.controller;

import org.example.clinic.config.ClinicTime;
import org.example.clinic.entity.User;
import org.example.clinic.security.AccessDeniedAuditLogger;
import org.example.clinic.service.AppointmentBookingService;
import org.example.clinic.service.BookableSlotService;
import org.example.clinic.service.AppointmentService;
import org.example.clinic.service.ClinicOfferingService;
import org.example.clinic.service.DeepSeekChatService;
import org.example.clinic.service.DoctorService;
import org.example.clinic.service.MedicalRecordService;
import org.example.clinic.service.NotificationService;
import org.example.clinic.service.PaymentOrderService;
import org.example.clinic.service.TransactionService;
import org.example.clinic.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Optional;
import java.util.stream.Stream;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
        controllers = {AuthController.class, PatientController.class},
        properties = {"spring.security.user.name=test", "spring.security.user.password=test"}
)
@AutoConfigureMockMvc(addFilters = false)
@WithMockUser(username = "patient@example.com", roles = "PATIENT")
class UserInputValidationTest {

    private static final String PATIENT_EMAIL = "patient@example.com";

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private UserService userService;
    @MockBean
    private ClinicTime clinicTime;
    @MockBean
    private AppointmentService appointmentService;
    @MockBean
    private org.example.clinic.service.AppointmentChangeService appointmentChangeService;
    @MockBean
    private DoctorService doctorService;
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
    private AccessDeniedAuditLogger accessDeniedAuditLogger;
    @MockBean
    private org.example.clinic.service.RescheduleOfferService rescheduleOfferService;
    @MockBean
    private org.example.clinic.service.ForcedRescheduleService forcedRescheduleService;

    @BeforeEach
    void setUpPatient() {
        when(userService.findByEmail(PATIENT_EMAIL))
                .thenReturn(Optional.of(User.builder().id(7).email(PATIENT_EMAIL).build()));
    }

    @Test
    void registrationAcceptsValidInputAndTrimsNameAndEmail() throws Exception {
        mockMvc.perform(post("/register")
                        .param("name", "  Alice Patient  ")
                        .param("email", "  alice@example.com  ")
                        .param("password", "password123"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"))
                .andExpect(flash().attribute("successMsg", "Registration successful! Please login."));

        verify(userService).register("Alice Patient", "alice@example.com", "password123", "PATIENT");
    }

    @ParameterizedTest(name = "registration rejects {0}")
    @MethodSource("invalidRegistrationInputs")
    void registrationRejectsInvalidInput(String caseName, String name, String email, String password) throws Exception {
        mockMvc.perform(post("/register")
                        .param("name", name)
                        .param("email", email)
                        .param("password", password))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/register"))
                .andExpect(flash().attributeExists("errorMsg"));

        verify(userService, never()).register(anyString(), anyString(), anyString(), eq("PATIENT"));
    }

    static Stream<Arguments> invalidRegistrationInputs() {
        String validEmail = "alice@example.com";
        String validPassword = "password123";
        return Stream.of(
                Arguments.of("blank name", "   ", validEmail, validPassword),
                Arguments.of("name shorter than 2 trimmed characters", " A ", validEmail, validPassword),
                Arguments.of("name longer than 100 characters", "A".repeat(101), validEmail, validPassword),
                Arguments.of("blank email", "Alice", "   ", validPassword),
                Arguments.of("invalid email format", "Alice", "not-an-email", validPassword),
                Arguments.of("email longer than 100 characters", "Alice", "a".repeat(90) + "@example.com", validPassword),
                Arguments.of("blank password", "Alice", validEmail, "   "),
                Arguments.of("password shorter than 8 characters", "Alice", validEmail, "1234567"),
                Arguments.of("password longer than 72 UTF-8 bytes", "Alice", validEmail, "é".repeat(37))
        );
    }

    @Test
    void duplicateRegistrationUsesNeutralMessageWithoutEchoingEmail() throws Exception {
        when(userService.register("Alice", "private@example.com", "password123", "PATIENT"))
                .thenThrow(new IllegalArgumentException("Email already registered: private@example.com"));

        mockMvc.perform(post("/register")
                        .param("name", "Alice")
                        .param("email", "private@example.com")
                        .param("password", "password123"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/register"))
                .andExpect(flash().attribute("errorMsg", "This email cannot be used for registration."));
    }

    @Test
    void profileUpdateTrimsIdentityAndBlankPasswordMeansUnchanged() throws Exception {
        mockMvc.perform(post("/patient/profile")
                        .param("name", "  Alice Patient  ")
                        .param("email", "  alice.new@example.com  ")
                        .param("newPassword", " ")
                        .param("confirmPassword", "ignored when blank"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/patient/profile"))
                .andExpect(flash().attribute("successMsg", "Profile updated successfully."));

        verify(userService).updateProfile(7, "Alice Patient", "alice.new@example.com", null);
    }

    @Test
    void profileUpdateRejectsMismatchedNewPassword() throws Exception {
        mockMvc.perform(post("/patient/profile")
                        .param("name", "Alice Patient")
                        .param("email", "alice@example.com")
                        .param("newPassword", "password123")
                        .param("confirmPassword", "password321"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/patient/profile"))
                .andExpect(flash().attributeExists("errorMsg"));

        verify(userService, never()).updateProfile(7, "Alice Patient", "alice@example.com", "password123");
    }
}
