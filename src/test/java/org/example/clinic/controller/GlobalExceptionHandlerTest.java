package org.example.clinic.controller;

import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.User;
import org.example.clinic.service.AppointmentBookingService;
import org.example.clinic.service.AppointmentService;
import org.example.clinic.service.AppointmentSlotService;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.test.context.support.WithMockUser;

import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(
        controllers = {PatientController.class, PatientChatController.class},
        properties = {"spring.security.user.name=test", "spring.security.user.password=test"}
)
@AutoConfigureMockMvc(addFilters = false)
@Import({GlobalExceptionHandler.class, PatientChatExceptionHandler.class})
@WithMockUser(username = "patient@example.com", roles = "PATIENT")
class GlobalExceptionHandlerTest {

    private static final String PATIENT_EMAIL = "patient@example.com";

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private UserService userService;
    @MockBean
    private AppointmentService appointmentService;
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
    private AppointmentSlotService appointmentSlotService;
    @MockBean
    private AppointmentBookingService appointmentBookingService;

    @BeforeEach
    void setUpPatient() {
        when(userService.findByEmail(PATIENT_EMAIL))
                .thenReturn(Optional.of(User.builder().id(1).email(PATIENT_EMAIL).build()));
    }

    @Test
    void cancellingAnotherPatientsAppointmentReturnsForbiddenView() throws Exception {
        when(appointmentService.findById(42))
                .thenReturn(Optional.of(Appointment.builder().id(42).patientId(2).build()));

        mockMvc.perform(post("/patient/appointments/42/cancel"))
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"))
                .andExpect(content().string(containsString("Access Denied")));
    }

    @Test
    void unexpectedMvcExceptionReturns500ViewWithoutLeakingMessage() throws Exception {
        when(appointmentService.findById(42)).thenThrow(new RuntimeException("database-secret-detail"));

        mockMvc.perform(post("/patient/appointments/42/cancel"))
                .andExpect(status().isInternalServerError())
                .andExpect(view().name("error/500"))
                .andExpect(content().string(containsString("Something went wrong while processing your request.")))
                .andExpect(content().string(not(containsString("database-secret-detail"))));
    }

    @Test
    void unexpectedChatExceptionReturnsJsonWithServerErrorStatus() throws Exception {
        when(deepSeekChatService.reply(eq("hello"), anyList()))
                .thenThrow(new IllegalStateException("private upstream details"));

        mockMvc.perform(post("/patient/api/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"hello\",\"history\":[]}"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.error").value("Internal server error"))
                .andExpect(content().string(not(containsString("private upstream details"))));
    }

    @Test
    void invalidChatRequestReturnsJsonWithBadRequestStatus() throws Exception {
        mockMvc.perform(post("/patient/api/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"\",\"history\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(400));
    }
}
