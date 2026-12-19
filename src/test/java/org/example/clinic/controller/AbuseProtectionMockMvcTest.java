package org.example.clinic.controller;

import jakarta.servlet.http.Cookie;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.RememberMeAuthenticationToken;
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
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(controllers = {AuthController.class, PatientChatController.class},
        properties = {
                "server.servlet.session.timeout=30m",
                "server.servlet.session.cookie.same-site=Lax",
                "server.servlet.session.cookie.http-only=true",
                "server.servlet.session.cookie.secure=true"
        })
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
    @Autowired
    private Environment environment;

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
        // MockMvc does not run the servlet container's session-cookie serializer. Verify the
        // configured attributes here; the embedded container applies them to the real cookie.
        assertThat(environment.getProperty("server.servlet.session.timeout")).isEqualTo("30m");
        assertThat(environment.getProperty("server.servlet.session.cookie.http-only", Boolean.class)).isTrue();
        assertThat(environment.getProperty("server.servlet.session.cookie.secure", Boolean.class)).isTrue();
        assertThat(environment.getProperty("server.servlet.session.cookie.same-site")).isEqualTo("Lax");
        MockHttpSession session = (MockHttpSession) successfulLogin.getRequest().getSession(false);
        SecurityContext securityContext = (SecurityContext) session.getAttribute(
                HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        ClinicPrincipal authenticatedPrincipal = (ClinicPrincipal) securityContext.getAuthentication().getPrincipal();
        assertThat(authenticatedPrincipal.getPassword()).isNull();

        for (int i = 0; i < 4; i++) postLogin(EMAIL, "wrong-password", CLIENT_IP);
        assertThat(loginAttemptService.isLocked(EMAIL, CLIENT_IP)).isFalse();
    }

    @Test
    void logoutRemovesRememberMeCookie() throws Exception {
        Cookie remembered = rememberLogin();
        mockMvc.perform(post("/logout").cookie(remembered).with(csrf()))
                .andExpect(redirectedUrl("/login?logout=true"))
                .andExpect(cookie().maxAge("remember-me", 0))
                .andExpect(unauthenticated());
    }

    @Test
    void changingPasswordInvalidatesPreviousRememberMeCookie() throws Exception {
        Cookie remembered = rememberLogin();
        String changed = passwordEncoder.encode("new-test-password");
        when(clinicUserDetailsService.loadUserByUsername(EMAIL)).thenReturn(new ClinicPrincipal(
                44, EMAIL, changed, List.of(new SimpleGrantedAuthority("ROLE_PATIENT"))));
        mockMvc.perform(get("/login").cookie(remembered))
                .andExpect(unauthenticated())
                .andExpect(view().name("auth/login"))
                .andExpect(cookie().maxAge("remember-me", 0));
    }

    @ParameterizedTest
    @ValueSource(strings = {"PATIENT", "DOCTOR", "ADMIN", "RECEPTIONIST"})
    void reopeningWithOnlyTheRememberMeCookieRestoresTheCorrectDashboard(String role) throws Exception {
        String hash = passwordEncoder.encode(PASSWORD);
        when(clinicUserDetailsService.loadUserByUsername(EMAIL)).thenAnswer(invocation ->
                new ClinicPrincipal(44, EMAIL, hash, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
        Cookie remembered = rememberLogin();
        String dashboard = "/" + role.toLowerCase(Locale.ROOT) + "/dashboard";
        for (String path : List.of("/", "/login")) {
            mockMvc.perform(get(path).cookie(remembered))
                    .andExpect(redirectedUrl(dashboard))
                    .andExpect(authenticated().withAuthentication(authentication -> {
                        assertThat(authentication).isInstanceOf(RememberMeAuthenticationToken.class);
                        ClinicPrincipal principal = (ClinicPrincipal) authentication.getPrincipal();
                        assertThat(principal.getId()).isEqualTo(44);
                        assertThat(principal.getPassword()).isNull();
                    }));
        }
    }

    private Cookie rememberLogin() throws Exception {
        return mockMvc.perform(post("/login").with(csrf())
                        .param("username", EMAIL).param("password", PASSWORD).param("remember-me", "on"))
                .andExpect(status().is3xxRedirection())
                .andExpect(cookie().maxAge("remember-me", 259200))
                .andExpect(cookie().httpOnly("remember-me", true))
                .andReturn().getResponse().getCookie("remember-me");
    }

    @Test
    void securityHeadersArePresentOnLoginAndSecureRequests() throws Exception {
        mockMvc.perform(get("/register"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"))
                .andExpect(header().string("Permissions-Policy", "camera=(), microphone=(), geolocation=(), payment=()"));

        mockMvc.perform(get("/error/403"))
                .andExpect(status().isOk())
                .andExpect(view().name("error/403"));

        mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"))
                .andExpect(header().string("Permissions-Policy", "camera=(), microphone=(), geolocation=(), payment=()"));

        mockMvc.perform(get("/login").secure(true))
                .andExpect(header().string("Strict-Transport-Security",
                        "max-age=31536000 ; includeSubDomains"));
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
