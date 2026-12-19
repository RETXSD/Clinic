package org.example.clinic.controller;

import org.example.clinic.config.ClinicTime;
import org.example.clinic.config.SecurityConfig;
import org.example.clinic.security.AccessDeniedAuditLogger;
import org.example.clinic.security.AccessPolicy;
import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.AppointmentType;
import org.example.clinic.entity.ClinicOffering;
import org.example.clinic.entity.PaymentOrder;
import org.example.clinic.entity.Specialization;
import org.example.clinic.entity.User;
import org.example.clinic.service.AppointmentBookingService;
import org.example.clinic.service.AppointmentService;
import org.example.clinic.service.BookableSlot;
import org.example.clinic.service.BookableSlotService;
import org.example.clinic.service.RescheduleOfferService;
import org.example.clinic.service.ForcedRescheduleService;
import org.example.clinic.service.ClinicOfferingService;
import org.example.clinic.service.DeepSeekChatService;
import org.example.clinic.service.ClinicUserDetailsService;
import org.example.clinic.service.DoctorService;
import org.example.clinic.service.MedicalRecordService;
import org.example.clinic.service.LoginAttemptService;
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
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(controllers = PatientController.class, properties = "clinic.operating-hours=08:00–22:00")
@AutoConfigureMockMvc
@Import({SecurityConfig.class, GlobalExceptionHandler.class, AccessDeniedAuditLogger.class, AccessPolicy.class})
@WithMockUser(username = "patient@example.com", authorities = {"ROLE_PATIENT", "PERM_APPOINTMENT_BOOK"})
class PatientBookingMockMvcTest {
    private static final String EMAIL = "patient@example.com";
    private static final int OFFERING_ID = 4;
    private static final LocalDate SLOT_DATE = LocalDate.of(2026, 12, 15);

    @Autowired private MockMvc mockMvc;
    @MockBean private ClinicUserDetailsService clinicUserDetailsService;
    @MockBean private LoginAttemptService loginAttemptService;
    @MockBean private UserService userService;
    @MockBean private ClinicTime clinicTime;
    @MockBean private AppointmentService appointmentService;
    @MockBean private org.example.clinic.service.AppointmentChangeService appointmentChangeService;
    @MockBean private DoctorService doctorService;
    @MockBean private MedicalRecordService medicalRecordService;
    @MockBean private NotificationService notificationService;
    @MockBean private TransactionService transactionService;
    @MockBean private DeepSeekChatService deepSeekChatService;
    @MockBean private ClinicOfferingService clinicOfferingService;
    @MockBean private PaymentOrderService paymentOrderService;
    @MockBean private AppointmentBookingService appointmentBookingService;
    @MockBean private BookableSlotService bookableSlotService;
    @MockBean private RescheduleOfferService rescheduleOfferService;
    @MockBean private ForcedRescheduleService forcedRescheduleService;

    @BeforeEach
    void setUp() {
        when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(User.builder().id(9).email(EMAIL).build()));
        when(notificationService.countUnread(9)).thenReturn(0);
        when(clinicOfferingService.findAllActive()).thenReturn(List.of(offering()));
        when(bookableSlotService.horizonDays()).thenReturn(14);
    }

    @Test
    void assistantKeepsItsTranscriptScopeWithinOneLoginOnly() throws Exception {
        MockHttpSession session = new MockHttpSession();
        var result = mockMvc.perform(get("/patient/assistant").session(session))
                .andExpect(status().isOk())
                .andExpect(view().name("patient/assistant"))
                .andReturn();
        String scope = (String) result.getModelAndView().getModel().get("chatScope");
        assertThat(scope).isNotBlank().isNotEqualTo(session.getId());
        assertThat(result.getResponse().getContentAsString())
                .contains("data-chat-scope=\"" + scope + "\"", "How do I book an appointment?", "Booking help only");

        var returning = mockMvc.perform(get("/patient/assistant").session(session)).andReturn();
        assertThat(returning.getModelAndView().getModel().get("chatScope")).isEqualTo(scope);
        when(deepSeekChatService.isConfigured()).thenReturn(true);
        var fresh = mockMvc.perform(get("/patient/assistant").session(new MockHttpSession())).andReturn();
        assertThat(fresh.getModelAndView().getModel().get("chatScope")).isNotNull().isNotEqualTo(scope);
        assertThat(fresh.getResponse().getContentAsString())
                .contains("What services and prices are available?", "How do I reschedule my visit?");
    }

    @Test
    void getWithoutOfferingShowsChooseServiceHintAndNoSlots() throws Exception {
        mockMvc.perform(get("/patient/appointments/book"))
                .andExpect(status().isOk())
                .andExpect(view().name("patient/book-appointment"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Clinic hours 08:00–22:00")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Choose a service to see available times.")))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("name=\"slot\""))));
    }

    @Test
    void getWithOfferingShowsItsBookableSlot() throws Exception {
        when(clinicOfferingService.findById(OFFERING_ID)).thenReturn(Optional.of(offering()));
        when(bookableSlotService.findBookable(Specialization.GENERAL)).thenReturn(List.of(
                new BookableSlot(22, 3, "Dr. Example", SLOT_DATE, LocalTime.of(10, 0),
                        LocalTime.of(11, 0), 10, 3, false)));

        mockMvc.perform(get("/patient/appointments/book").param("offeringId", String.valueOf(OFFERING_ID)))
                .andExpect(status().isOk())
                .andExpect(view().name("patient/book-appointment"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Tue, 15 Dec 2026")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("10:00–11:00")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("3 of 10 left")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Dr. Example")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("General consultation · GENERAL · Rp 125</option>")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("22|2026-12-15")));

        verify(bookableSlotService).findBookable(Specialization.GENERAL);
    }

    @Test
    void postSuccessBooksSelectedScheduleAndRedirectsToCheckout() throws Exception {
        when(paymentOrderService.isConfigured()).thenReturn(true);
        when(clinicOfferingService.findById(OFFERING_ID)).thenReturn(Optional.of(offering()));
        when(appointmentBookingService.book(any(Appointment.class), eq(22), eq(SLOT_DATE)))
                .thenReturn(PaymentOrder.builder().id(77).build());
        when(paymentOrderService.checkoutUrl(77, 9)).thenReturn("https://payments.example/checkout");

        mockMvc.perform(post("/patient/appointments/book").with(csrf())
                        .param("offeringId", String.valueOf(OFFERING_ID))
                        .param("slot", "22|2026-12-15")
                        .param("notes", "Follow-up"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("https://payments.example/checkout"));

        org.mockito.ArgumentCaptor<Appointment> captor = org.mockito.ArgumentCaptor.forClass(Appointment.class);
        verify(appointmentBookingService).book(captor.capture(), eq(22), eq(SLOT_DATE));
        Appointment appointment = captor.getValue();
        assertThat(appointment.getPatientId()).isEqualTo(9);
        assertThat(appointment.getServiceId()).isEqualTo(OFFERING_ID);
        assertThat(appointment.getServiceNameSnapshot()).isEqualTo("General consultation");
        assertThat(appointment.getServicePriceSnapshot()).isEqualByComparingTo("125.00");
        assertThat(appointment.getType()).isEqualTo(AppointmentType.SPECIALIST);
        assertThat(appointment.getSpecialization()).isEqualTo(Specialization.GENERAL);
        assertThat(appointment.getNotes()).isEqualTo("Follow-up");
    }

    @Test
    void tamperedScheduleWithAnotherSpecializationShowsFriendlyFlashError() throws Exception {
        when(paymentOrderService.isConfigured()).thenReturn(true);
        when(clinicOfferingService.findById(OFFERING_ID)).thenReturn(Optional.of(offering()));
        when(appointmentBookingService.book(any(Appointment.class), eq(999), eq(SLOT_DATE)))
                .thenThrow(new IllegalArgumentException("The selected doctor does not match this service."));

        mockMvc.perform(post("/patient/appointments/book").with(csrf())
                        .param("offeringId", String.valueOf(OFFERING_ID))
                        .param("slot", "999|2026-12-15"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/patient/appointments/book?offeringId=4"))
                .andExpect(flash().attribute("errorMsg", "The selected doctor does not match this service."));
    }

    @Test
    void malformedSlotShowsFriendlyMessageWithoutCallingBookingService() throws Exception {
        when(paymentOrderService.isConfigured()).thenReturn(true);
        when(clinicOfferingService.findById(OFFERING_ID)).thenReturn(Optional.of(offering()));

        mockMvc.perform(post("/patient/appointments/book").with(csrf())
                        .param("offeringId", String.valueOf(OFFERING_ID))
                        .param("slot", "not-a-slot"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/patient/appointments/book?offeringId=4"))
                .andExpect(flash().attribute("errorMsg", "Please choose a time slot."));

        verify(appointmentBookingService, never()).book(any(), any(), any());
    }

    @Test
    void unknownOrInactiveOfferingReturnsNotFoundView() throws Exception {
        when(clinicOfferingService.findById(100)).thenReturn(Optional.empty());
        when(clinicOfferingService.findById(101)).thenReturn(Optional.of(
                ClinicOffering.builder().id(101).active(false).build()));

        mockMvc.perform(get("/patient/appointments/book").param("offeringId", "100"))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
        mockMvc.perform(get("/patient/appointments/book").param("offeringId", "101"))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
    }

    private ClinicOffering offering() {
        return ClinicOffering.builder().id(OFFERING_ID).name("General consultation")
                .type(AppointmentType.SPECIALIST).specialization(Specialization.GENERAL)
                .price(new BigDecimal("125.00")).active(true).build();
    }
}
