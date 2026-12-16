package org.example.clinic.controller;

import org.example.clinic.config.ClinicTime;
import org.example.clinic.security.AccessDeniedAuditLogger;
import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.AppointmentType;
import org.example.clinic.entity.ClinicOffering;
import org.example.clinic.entity.PaymentOrder;
import org.example.clinic.entity.User;
import org.example.clinic.security.ClinicPrincipal;
import org.example.clinic.service.AppointmentBookingService;
import org.example.clinic.service.AppointmentService;
import org.example.clinic.service.BookableSlotService;
import org.example.clinic.service.ClinicOfferingService;
import org.example.clinic.service.DeepSeekChatService;
import org.example.clinic.service.ChatRateLimitService;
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
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.test.context.support.WithMockUser;

import java.util.Optional;
import java.util.List;
import java.math.BigDecimal;
import java.time.LocalDate;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;

@WebMvcTest(
        controllers = {PatientController.class, PatientChatController.class},
        properties = {"spring.security.user.name=test", "spring.security.user.password=test"}
)
@AutoConfigureMockMvc(addFilters = false)
@Import({GlobalExceptionHandler.class, PatientChatExceptionHandler.class, AccessDeniedAuditLogger.class})
@WithMockUser(username = "patient@example.com", roles = "PATIENT")
class GlobalExceptionHandlerTest {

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
    private ChatRateLimitService chatRateLimitService;
    @MockBean
    private ClinicOfferingService clinicOfferingService;
    @MockBean
    private PaymentOrderService paymentOrderService;
    @MockBean
    private BookableSlotService bookableSlotService;
    @MockBean
    private AppointmentBookingService appointmentBookingService;
    @MockBean
    private org.example.clinic.service.RescheduleOfferService rescheduleOfferService;
    @MockBean
    private org.example.clinic.service.ForcedRescheduleService forcedRescheduleService;

    @BeforeEach
    void setUpPatient() {
        when(userService.findByEmail(PATIENT_EMAIL))
                .thenReturn(Optional.of(User.builder().id(1).email(PATIENT_EMAIL).build()));
        when(chatRateLimitService.acquire(any(Integer.class)))
                .thenReturn(new ChatRateLimitService.Decision(true, 0));
    }

    @Test
    void serviceSecurityExceptionDuringCancellationReturnsForbiddenView() throws Exception {
        doThrow(new SecurityException("appointment ownership check rejected the cancellation"))
                .when(appointmentChangeService).cancel(eq(42), any(), isNull());

        mockMvc.perform(post("/patient/appointments/42/cancel"))
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"))
                .andExpect(content().string(containsString("Access Denied")));
    }

    @Test
    void unexpectedCancellationFailureUsesGenericFlashMessage() throws Exception {
        doThrow(new RuntimeException("database-secret-detail"))
                .when(appointmentChangeService).cancel(eq(42), any(), isNull());

        mockMvc.perform(post("/patient/appointments/42/cancel"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("errorMsg", "Something went wrong. Please try again."));
    }

    @Test
    void unexpectedChatExceptionReturnsJsonWithServerErrorStatus() throws Exception {
        when(deepSeekChatService.reply(eq("hello"), anyList()))
                .thenThrow(new IllegalStateException("private upstream details"));

        mockMvc.perform(post("/patient/api/chat")
                        .with(user(new ClinicPrincipal(1, PATIENT_EMAIL, "unused", List.of())))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"hello\",\"history\":[]}"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.reply").value("The assistant is temporarily unavailable. Please try again shortly."))
                .andExpect(jsonPath("$.urgency").value("INFO"))
                .andExpect(jsonPath("$.suggestedBooking").doesNotExist())
                .andExpect(content().string(not(containsString("private upstream details"))));
    }

    @Test
    void springClientErrorReturnsGenericBadRequestView() throws Exception {
        mockMvc.perform(post("/patient/appointments/book"))
                .andExpect(status().isBadRequest())
                .andExpect(view().name("error/400"))
                .andExpect(content().string(containsString("Bad Request")));
    }

    @Test
    void unexpectedBookingFailureUsesGenericMessage() throws Exception {
        when(paymentOrderService.isConfigured())
                .thenThrow(new DataAccessResourceFailureException("database-secret-detail"));

        mockMvc.perform(post("/patient/appointments/book")
                        .param("offeringId", "2")
                        .param("slot", "6|2035-04-05"))
                .andExpect(redirectedUrl("/patient/appointments/book?offeringId=2"))
                .andExpect(flash().attribute("errorMsg", "Booking failed. Please try again."));
    }

    @Test
    void bookingBusinessFailureKeepsItsUserFacingMessage() throws Exception {
        when(paymentOrderService.isConfigured()).thenReturn(true);
        when(clinicOfferingService.findById(2)).thenReturn(Optional.empty());

        mockMvc.perform(post("/patient/appointments/book")
                        .param("offeringId", "2")
                        .param("slot", "6|2035-04-05"))
                .andExpect(redirectedUrl("/patient/appointments/book?offeringId=2"))
                .andExpect(flash().attribute("errorMsg", "This service is no longer available."));
    }

    @Test
    void checkoutFailureUsesGenericMessageWithoutDetails() throws Exception {
        when(paymentOrderService.isConfigured()).thenReturn(true);
        when(clinicOfferingService.findById(2)).thenReturn(Optional.of(ClinicOffering.builder()
                .id(2).name("Consultation").type(AppointmentType.SPECIALIST)
                .price(new BigDecimal("100")).active(true).build()));
        when(appointmentBookingService.book(any(Appointment.class), eq(6), any(LocalDate.class)))
                .thenReturn(PaymentOrder.builder().id(7).build());
        when(paymentOrderService.checkoutUrl(7, 1))
                .thenThrow(new DataAccessResourceFailureException("checkout-secret-detail"));

        mockMvc.perform(post("/patient/appointments/book")
                        .param("offeringId", "2")
                        .param("slot", "6|2035-04-05"))
                .andExpect(redirectedUrl("/patient/transactions"))
                .andExpect(flash().attribute("errorMsg",
                        "Your appointment is saved, but payment could not be started. Retry it from Transactions."));
    }

    @Test
    void invalidChatRequestReturnsJsonWithBadRequestStatus() throws Exception {
        mockMvc.perform(post("/patient/api/chat")
                        .with(user(new ClinicPrincipal(1, PATIENT_EMAIL, "unused", List.of())))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"\",\"history\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.reply").value("The assistant is temporarily unavailable. Please try again shortly."))
                .andExpect(jsonPath("$.urgency").value("INFO"));
    }
}
