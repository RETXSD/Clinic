package org.example.clinic.controller;

import org.example.clinic.config.SecurityConfig;
import org.example.clinic.security.AccessDeniedAuditLogger;
import org.example.clinic.entity.AppointmentType;
import org.example.clinic.entity.ClinicOffering;
import org.example.clinic.entity.Specialization;
import org.example.clinic.security.ClinicPrincipal;
import org.example.clinic.service.AssistantAnswer;
import org.example.clinic.service.ChatRateLimitService;
import org.example.clinic.service.ClinicOfferingService;
import org.example.clinic.service.ClinicUserDetailsService;
import org.example.clinic.service.DeepSeekChatService;
import org.example.clinic.service.LoginAttemptService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PatientChatController.class)
@Import({SecurityConfig.class, LoginAttemptService.class, PatientChatExceptionHandler.class,
        AccessDeniedAuditLogger.class})
class PatientChatFailureMockMvcTest {
    private static final String UPSTREAM_DETAIL = "private upstream exception detail";
    private static final String GENERIC_UNAVAILABLE = "The assistant is temporarily unavailable. Please try again shortly.";

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private ClinicUserDetailsService userDetailsService;

    @MockBean
    private DeepSeekChatService chatService;

    @MockBean
    private ChatRateLimitService rateLimitService;

    @MockBean
    private ClinicOfferingService offeringService;

    @BeforeEach
    void allowRequestsByDefault() {
        when(rateLimitService.acquire(77)).thenReturn(new ChatRateLimitService.Decision(true, 0));
    }

    @Test
    void deepSeekFailureReturnsSafe502Json() throws Exception {
        when(chatService.reply(anyString(), anyList()))
                .thenThrow(new DeepSeekChatService.DeepSeekChatException(UPSTREAM_DETAIL));

        String body = sendChat("hello")
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.reply").value(GENERIC_UNAVAILABLE))
                .andExpect(jsonPath("$.urgency").value("INFO"))
                .andExpect(jsonPath("$.suggestedBooking").doesNotExist())
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain(UPSTREAM_DETAIL, "DEEPSEEK_API_KEY", "HTTP 401", "HTTP 402",
                "HTTP 403", "HTTP 429", "HTTP 5xx");
    }

    @Test
    void missingDeepSeekConfigurationReturnsSafe503Json() throws Exception {
        DeepSeekChatService.ChatbotNotConfiguredException exception =
                new DeepSeekChatService.ChatbotNotConfiguredException();
        when(chatService.reply(anyString(), anyList())).thenThrow(exception);

        String body = sendChat("hello")
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.reply").value(GENERIC_UNAVAILABLE))
                .andExpect(jsonPath("$.urgency").value("INFO"))
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain(exception.getMessage(), "DEEPSEEK_API_KEY", "HTTP 401", "HTTP 5xx");
    }

    @Test
    void rateLimitReturns429RetryAfterAndSameResponseShape() throws Exception {
        when(rateLimitService.acquire(77)).thenReturn(new ChatRateLimitService.Decision(false, 42));

        String body = sendChat("hello")
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "42"))
                .andExpect(jsonPath("$.reply").value(GENERIC_UNAVAILABLE))
                .andExpect(jsonPath("$.urgency").value("INFO"))
                .andExpect(jsonPath("$.suggestedBooking").doesNotExist())
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain(UPSTREAM_DETAIL, "DEEPSEEK_API_KEY", "HTTP 429");
        verify(chatService, never()).reply(anyString(), anyList());
    }

    @Test
    void forbiddenExceptionUsesGenericJsonMessage() throws Exception {
        when(rateLimitService.acquire(77)).thenThrow(new SecurityException("private access detail"));

        String body = sendChat("hello")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.reply").value(GENERIC_UNAVAILABLE))
                .andExpect(jsonPath("$.urgency").value("INFO"))
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain("private access detail");
    }

    @Test
    void doctorDeniedByPatientUrlRuleGetsJson403() throws Exception {
        ClinicPrincipal doctor = new ClinicPrincipal(4, "doctor@example.invalid", "unused",
                List.of(() -> "ROLE_DOCTOR"));

        mockMvc.perform(post("/patient/api/chat")
                        .with(user(doctor))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"hello\",\"history\":[]}"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.reply").value(GENERIC_UNAVAILABLE))
                .andExpect(jsonPath("$.urgency").value("INFO"))
                .andExpect(jsonPath("$.suggestedBooking").doesNotExist());

        verify(chatService, never()).reply(anyString(), anyList());
    }

    @Test
    void keywordEmergencyOverridesRoutineAndRemovesBookingSuggestion() throws Exception {
        when(chatService.reply(anyString(), anyList())).thenReturn(
                new AssistantAnswer("A stroke needs urgent assessment.", "ROUTINE", Specialization.CARDIOLOGY));
        when(offeringService.findAllActive()).thenReturn(List.of(offering(1, "Cardiology", true)));

        sendChat("I think someone is having a stroke")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.urgency").value("EMERGENCY"))
                .andExpect(jsonPath("$.reply").value(org.hamcrest.Matchers.containsString("119")))
                .andExpect(jsonPath("$.reply").value(org.hamcrest.Matchers.containsString("112")))
                .andExpect(jsonPath("$.suggestedBooking").doesNotExist());
    }

    @Test
    void cardiologyAnswerSuggestsFirstActiveOfferingByName() throws Exception {
        when(chatService.reply(anyString(), anyList())).thenReturn(
                new AssistantAnswer("A heart specialist may help.", "ROUTINE", Specialization.CARDIOLOGY));
        when(offeringService.findAllActive()).thenReturn(List.of(
                offering(12, "Zeta Cardiology", true),
                offering(10, "A Cardiology", false),
                offering(11, "B Cardiology", true)));

        sendChat("Tell me about palpitations")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.urgency").value("ROUTINE"))
                .andExpect(jsonPath("$.suggestedBooking.offeringId").value(11))
                .andExpect(jsonPath("$.suggestedBooking.offeringName").value("B Cardiology"));
    }

    @Test
    void specializationWithoutAnActiveOfferingHasNoSuggestion() throws Exception {
        when(chatService.reply(anyString(), anyList())).thenReturn(
                new AssistantAnswer("A heart specialist may help.", "ROUTINE", Specialization.CARDIOLOGY));
        when(offeringService.findAllActive()).thenReturn(List.of(offering(10, "Inactive Cardiology", false)));

        sendChat("Tell me about palpitations")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.suggestedBooking").doesNotExist());
    }

    private org.springframework.test.web.servlet.ResultActions sendChat(String message) throws Exception {
        ClinicPrincipal principal = new ClinicPrincipal(77, "patient@example.invalid", "unused",
                List.of(() -> "ROLE_PATIENT"));
        String json = "{\"message\":\"" + message + "\",\"history\":[]}";
        return mockMvc.perform(post("/patient/api/chat")
                .with(user(principal))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private ClinicOffering offering(int id, String name, boolean active) {
        return ClinicOffering.builder()
                .id(id)
                .name(name)
                .code("CHAT-" + id)
                .type(AppointmentType.SPECIALIST)
                .specialization(Specialization.CARDIOLOGY)
                .price(new BigDecimal("100.00"))
                .active(active)
                .build();
    }
}
