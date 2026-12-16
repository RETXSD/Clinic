package org.example.clinic.controller;

import org.example.clinic.config.ClinicTime;
import org.example.clinic.security.AccessDeniedAuditLogger;
import org.example.clinic.entity.User;
import org.example.clinic.service.AppointmentService;
import org.example.clinic.service.ClinicOfferingService;
import org.example.clinic.service.DoctorService;
import org.example.clinic.service.MedicalRecordService;
import org.example.clinic.service.NotificationService;
import org.example.clinic.service.PaymentOrderService;
import org.example.clinic.service.QueueService;
import org.example.clinic.service.TransactionService;
import org.example.clinic.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Optional;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(controllers = {ClinicOfferingController.class, ReceptionistController.class})
@Import({GlobalExceptionHandler.class, AccessDeniedAuditLogger.class})
class UnknownLookupErrorPageTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private UserService userService;
    @MockBean
    private ClinicTime clinicTime;
    @MockBean
    private ClinicOfferingService clinicOfferingService;
    @MockBean
    private NotificationService notificationService;
    @MockBean
    private AppointmentService appointmentService;
    @MockBean
    private org.example.clinic.service.AppointmentChangeService appointmentChangeService;
    @MockBean
    private QueueService queueService;
    @MockBean
    private MedicalRecordService medicalRecordService;
    @MockBean
    private TransactionService transactionService;
    @MockBean
    private DoctorService doctorService;
    @MockBean
    private PaymentOrderService paymentOrderService;
    @MockBean private org.example.clinic.service.RescheduleOfferService rescheduleOfferService;

    @BeforeEach
    void setUpUser() {
        when(userService.findByEmail("test@example.com"))
                .thenReturn(Optional.of(User.builder().id(1).email("test@example.com").build()));
    }

    @Test
    void unknownOfferingReturnsNotFoundView() throws Exception {
        when(clinicOfferingService.findById(999)).thenReturn(Optional.empty());

        mockMvc.perform(get("/admin/services/999/edit")
                        .with(user("test@example.com").roles("ADMIN")))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
    }

    @Test
    void unknownDoctorReturnsNotFoundView() throws Exception {
        when(doctorService.findById(999)).thenReturn(Optional.empty());

        mockMvc.perform(get("/receptionist/appointments/doctor/999")
                        .with(user("test@example.com").roles("RECEPTIONIST")))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
    }
}
