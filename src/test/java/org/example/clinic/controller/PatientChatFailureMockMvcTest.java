package org.example.clinic.controller;

import org.example.clinic.config.SecurityConfig;
import org.example.clinic.security.ClinicPrincipal;
import org.example.clinic.service.ChatRateLimitService;
import org.example.clinic.service.DeepSeekChatService;
import org.example.clinic.service.LoginAttemptService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PatientChatController.class)
@Import({SecurityConfig.class, LoginAttemptService.class, PatientChatExceptionHandler.class})
class PatientChatFailureMockMvcTest {
    private static final String UPSTREAM_DETAIL = "private upstream exception detail";

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private DeepSeekChatService chatService;

    @MockBean
    private ChatRateLimitService rateLimitService;

    @Test
    void deepSeekFailureReturnsSafe502Json() throws Exception {
        when(rateLimitService.acquire(77)).thenReturn(new ChatRateLimitService.Decision(true, 0));
        when(chatService.reply(anyString(), anyList()))
                .thenThrow(new DeepSeekChatService.DeepSeekChatException(UPSTREAM_DETAIL));

        String body = sendChat()
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.reply").value("Unable to contact DeepSeek right now. Please try again shortly."))
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain(UPSTREAM_DETAIL);
    }

    @Test
    void missingDeepSeekConfigurationReturnsSafe503Json() throws Exception {
        when(rateLimitService.acquire(77)).thenReturn(new ChatRateLimitService.Decision(true, 0));
        DeepSeekChatService.ChatbotNotConfiguredException exception =
                new DeepSeekChatService.ChatbotNotConfiguredException();
        when(chatService.reply(anyString(), anyList())).thenThrow(exception);

        String body = sendChat()
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.reply").value(
                        "Chatbot is not configured. Set the DEEPSEEK_API_KEY environment variable and restart the application."))
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain(exception.getMessage());
    }

    @Test
    void rateLimitReturns429RetryAfterAndSafeJson() throws Exception {
        when(rateLimitService.acquire(77)).thenReturn(new ChatRateLimitService.Decision(false, 42));

        String body = sendChat()
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "42"))
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.error").value(
                        "You've sent too many messages. Please wait a moment and try again."))
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain(UPSTREAM_DETAIL);
        verify(chatService, never()).reply(anyString(), anyList());
    }

    private org.springframework.test.web.servlet.ResultActions sendChat() throws Exception {
        ClinicPrincipal principal = new ClinicPrincipal(77, "patient@example.invalid", "unused",
                List.of(() -> "ROLE_PATIENT"));
        return mockMvc.perform(post("/patient/api/chat")
                .with(user(principal))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"hello\",\"history\":[]}"));
    }
}
