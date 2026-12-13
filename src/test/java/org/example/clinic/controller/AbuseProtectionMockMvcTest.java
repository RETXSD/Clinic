package org.example.clinic.controller;

import org.example.clinic.config.SecurityConfig;
import org.example.clinic.security.AccessDeniedAuditLogger;
import org.example.clinic.security.ClinicPrincipal;
import org.example.clinic.service.ChatRateLimitService;
import org.example.clinic.service.ClinicUserDetailsService;
import org.example.clinic.service.DeepSeekChatService;
import org.example.clinic.service.ClinicOfferingService;
import org.example.clinic.service.LoginAttemptEventListener;
import org.example.clinic.service.LoginAttemptService;
import org.example.clinic.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(controllers = {AuthController.class, PatientChatController.class})
@Import({SecurityConfig.class, LoginAttemptService.class, LoginAttemptEventListener.class,
        ChatRateLimitService.class, PatientChatExceptionHandler.class, AccessDeniedAuditLogger.class,
        AbuseProtectionMockMvcTest.ClockConfig.class})
class AbuseProtectionMockMvcTest {
    private static final String EMAIL = "person@example.com";
    private static final String PASSWORD = "correct-password";
    private static final String CLIENT_IP = "203.0.113.20";
    private static final String FAILURE_URL = "/login?error=true";
    private static final String RATE_LIMIT_MESSAGE = "The assistant is temporarily unavailable. Please try again shortly.";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private LoginAttemptService loginAttemptService;

    @MockBean
    private ClinicUserDetailsService clinicUserDetailsService;
    @MockBean
    private UserService userService;
    @MockBean
    private DeepSeekChatService deepSeekChatService;
    @MockBean
    private ClinicOfferingService clinicOfferingService;

    @BeforeEach
    void stubLoginUser() {
        String encodedPassword = passwordEncoder.encode(PASSWORD);
        when(clinicUserDetailsService.loadUserByUsername(anyString())).thenAnswer(invocation -> {
            String username = invocation.getArgument(0);
            return new ClinicPrincipal(44, username, encodedPassword,
                    List.of(new SimpleGrantedAuthority("ROLE_PATIENT")));
        });
    }

    @Test
    void sixthWrongPasswordAndCorrectPasswordWhileLockedUseTheGenericFailure() throws Exception {
        for (int i = 0; i < 5; i++) {
            assertThat(postLogin(EMAIL, "wrong-password", CLIENT_IP).getResponse().getRedirectedUrl())
                    .isEqualTo(FAILURE_URL);
        }
        assertThat(loginAttemptService.isLocked(EMAIL, CLIENT_IP)).isTrue();

        MvcResult sixthWrongAttempt = postLogin(EMAIL, "wrong-password", CLIENT_IP);
        assertThat(loginAttemptService.isLocked(EMAIL, CLIENT_IP)).isTrue();
        MvcResult correctPasswordWhileLocked = postLogin(EMAIL, PASSWORD, CLIENT_IP);

        assertThat(sixthWrongAttempt.getResponse().getRedirectedUrl()).isEqualTo(FAILURE_URL);
        assertThat(correctPasswordWhileLocked.getResponse().getRedirectedUrl()).isEqualTo(FAILURE_URL);
        mockMvc.perform(get("/login").param("error", "true"))
                .andExpect(view().name("auth/login"))
                .andExpect(model().attribute("errorMsg", "Invalid email or password."));
    }

    @Test
    void successfulLoginBeforeTheLimitWorksAndClearsTheFailureCount() throws Exception {
        for (int i = 0; i < 4; i++) postLogin(EMAIL, "wrong-password", CLIENT_IP);

        MvcResult successfulLogin = postLogin(EMAIL, PASSWORD, CLIENT_IP);
        assertThat(successfulLogin.getResponse().getRedirectedUrl())
                .isEqualTo("/patient/dashboard");
        MockHttpSession session = (MockHttpSession) successfulLogin.getRequest().getSession(false);
        SecurityContext securityContext = (SecurityContext) session.getAttribute(
                HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        ClinicPrincipal authenticatedPrincipal = (ClinicPrincipal) securityContext.getAuthentication().getPrincipal();
        assertThat(authenticatedPrincipal.getPassword()).isNull();

        for (int i = 0; i < 4; i++) postLogin(EMAIL, "wrong-password", CLIENT_IP);
        assertThat(loginAttemptService.isLocked(EMAIL, CLIENT_IP)).isFalse();
    }

    @Test
    void chatLimitIsPerAuthenticatedUserAndReturnsRetryAfter() throws Exception {
        ClinicPrincipal firstUser = patientPrincipal(501);
        ClinicPrincipal secondUser = patientPrincipal(502);

        for (int i = 0; i < 10; i++) {
            postChat(firstUser).andExpect(status().isOk());
        }
        postChat(firstUser)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "60"))
                .andExpect(jsonPath("$.reply").value(RATE_LIMIT_MESSAGE))
                .andExpect(jsonPath("$.urgency").value("INFO"));

        postChat(secondUser).andExpect(status().isOk());
    }

    private MvcResult postLogin(String username, String password, String remoteAddress) throws Exception {
        return mockMvc.perform(post("/login")
                        .param("username", username)
                        .param("password", password)
                        .with(request -> {
                            request.setRemoteAddr(remoteAddress);
                            return request;
                        })
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andReturn();
    }

    private org.springframework.test.web.servlet.ResultActions postChat(ClinicPrincipal principal) throws Exception {
        return mockMvc.perform(post("/patient/api/chat")
                .with(user(principal))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"cpr\"}"));
    }

    private ClinicPrincipal patientPrincipal(Integer id) {
        return new ClinicPrincipal(id, "patient" + id + "@example.com", "unused",
                List.of(new SimpleGrantedAuthority("ROLE_PATIENT")));
    }

    @TestConfiguration
    static class ClockConfig {
        @Bean
        @Primary
        Clock testClock() {
            return Clock.fixed(Instant.parse("2026-12-11T00:00:00Z"), ZoneOffset.UTC);
        }
    }
}
