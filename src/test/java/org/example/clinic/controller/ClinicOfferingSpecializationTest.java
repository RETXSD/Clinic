package org.example.clinic.controller;

import org.example.clinic.config.SecurityConfig;
import org.example.clinic.security.AccessDeniedAuditLogger;
import org.example.clinic.security.ClinicPrincipal;
import org.example.clinic.entity.AppointmentType;
import org.example.clinic.entity.ClinicOffering;
import org.example.clinic.service.ClinicOfferingService;
import org.example.clinic.service.ClinicUserDetailsService;
import org.example.clinic.service.LoginAttemptService;
import org.example.clinic.service.NotificationService;
import org.example.clinic.service.UserService;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = ClinicOfferingController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class, AccessDeniedAuditLogger.class})
class ClinicOfferingSpecializationTest {
    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private ClinicUserDetailsService clinicUserDetailsService;
    @MockBean
    private LoginAttemptService loginAttemptService;
    @MockBean
    private ClinicOfferingService offeringService;
    @MockBean
    private UserService userService;
    @MockBean
    private NotificationService notificationService;

    @ParameterizedTest
    @ValueSource(strings = {"MCU", "SPECIALIST"})
    void creatingEitherOfferingTypeRequiresSpecialization(String type) throws Exception {
        mockMvc.perform(post("/admin/services/new")
                        .with(user(admin())).with(csrf())
                        .param("code", "TEST-SERVICE")
                        .param("name", "Test service")
                        .param("type", type)
                        .param("specialization", "")
                        .param("price", "100000"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/services"))
                .andExpect(flash().attribute("errorMsg",
                        "Choose a specialization for this service offering."));

        verify(offeringService, never()).save(any(ClinicOffering.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"MCU", "SPECIALIST"})
    void updatingEitherOfferingTypeRequiresSpecialization(String type) throws Exception {
        when(offeringService.findById(12)).thenReturn(Optional.of(ClinicOffering.builder()
                .id(12).code("OLD-SERVICE").name("Old service").type(AppointmentType.valueOf(type))
                .price(new BigDecimal("100000")).active(true).build()));

        mockMvc.perform(post("/admin/services/12/edit")
                        .with(user(admin())).with(csrf())
                        .param("code", "TEST-SERVICE")
                        .param("name", "Test service")
                        .param("type", type)
                        .param("specialization", "")
                        .param("price", "100000"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/services"))
                .andExpect(flash().attribute("errorMsg",
                        "Choose a specialization for this service offering."));

        verify(offeringService, never()).update(any(ClinicOffering.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"new", "12/edit"})
    void canSaveAServiceWithoutADurationField(String action) throws Exception {
        boolean editing = "12/edit".equals(action);
        if (editing) {
            when(offeringService.findById(12)).thenReturn(Optional.of(
                    ClinicOffering.builder().id(12).active(true).build()));
        }

        mockMvc.perform(post("/admin/services/" + action).with(user(admin())).with(csrf())
                        .param("code", "GENERAL-CONSULT")
                        .param("name", "General consultation")
                        .param("type", "SPECIALIST")
                        .param("specialization", "GENERAL")
                        .param("price", "125000"))
                .andExpect(redirectedUrl("/admin/services"))
                .andExpect(flash().attributeExists("successMsg"));

        if (editing) {
            verify(offeringService).update(any(ClinicOffering.class));
        } else {
            verify(offeringService).save(any(ClinicOffering.class));
        }
    }

    private ClinicPrincipal admin() {
        return new ClinicPrincipal(1, "admin@example.com", "unused",
                List.of(() -> "ROLE_ADMIN"));
    }
}
