package org.example.clinic.controller;

import org.example.clinic.security.ClinicPrincipal;
import org.example.clinic.service.ClinicUserDetailsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.servlet.session.timeout=30m",
        "server.servlet.session.cookie.same-site=Lax",
        "server.servlet.session.cookie.http-only=true",
        "server.servlet.session.cookie.secure=true",
        "clinic.payments.cleanup-initial-delay-ms=2147483647"
})
class SessionCookieIntegrationTest {
    private static final String EMAIL = "cookie-test@example.invalid";
    private static final String PASSWORD = "test-password-123";

    @LocalServerPort
    private int port;
    @Autowired
    private TestRestTemplate rest;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @MockBean
    private ClinicUserDetailsService userDetailsService;

    @BeforeEach
    void stubUser() {
        String hash = passwordEncoder.encode(PASSWORD);
        when(userDetailsService.loadUserByUsername(EMAIL)).thenAnswer(invocation -> new ClinicPrincipal(7, EMAIL,
                hash, List.of(new SimpleGrantedAuthority("ROLE_PATIENT"))));
    }

    @Test
    void loginResponseSetsSecureHttpOnlySameSiteCookieAndRotatesSessionId() {
        login(false);
    }

    @Test
    void rememberMeCookieLastsThreeDaysAndUsesTheSecureCookiePolicy() {
        String rememberCookie = login(true).getHeaders().get(HttpHeaders.SET_COOKIE).stream()
                .filter(value -> value.startsWith("remember-me=")).findFirst().orElseThrow();
        assertThat(rememberCookie).contains("Max-Age=259200", "HttpOnly", "Secure", "SameSite=Lax", "Path=/");
    }

    private ResponseEntity<String> login(boolean rememberMe) {
        ResponseEntity<String> loginPage = rest.getForEntity(url("/login"), String.class);
        String initialSetCookie = loginPage.getHeaders().getFirst(HttpHeaders.SET_COOKIE);
        assertThat(initialSetCookie).contains("JSESSIONID", "HttpOnly", "Secure", "SameSite=Lax");
        String initialCookie = initialSetCookie.substring(0, initialSetCookie.indexOf(';'));
        String csrfToken = findCsrfToken(loginPage.getBody());

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        headers.add(HttpHeaders.COOKIE, initialCookie);
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("username", EMAIL);
        form.add("password", PASSWORD);
        if (rememberMe) form.add("remember-me", "on");
        form.add("_csrf", csrfToken);
        ResponseEntity<String> response = rest.exchange(url("/login"), HttpMethod.POST,
                new HttpEntity<>(form, headers), String.class);

        assertThat(response.getStatusCode().is3xxRedirection()).isTrue();
        assertThat(response.getHeaders().getLocation()).hasPath("/patient/dashboard");
        var cookies = response.getHeaders().get(HttpHeaders.SET_COOKIE);
        if (!rememberMe) assertThat(cookies).noneMatch(value -> value.startsWith("remember-me="));
        String authenticatedSetCookie = cookies.stream().filter(value -> value.startsWith("JSESSIONID="))
                .findFirst().orElseThrow();
        assertThat(authenticatedSetCookie).contains("JSESSIONID", "HttpOnly", "Secure", "SameSite=Lax");
        assertThat(authenticatedSetCookie.substring(0, authenticatedSetCookie.indexOf(';')))
                .isNotEqualTo(initialCookie);
        return response;
    }

    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    private String findCsrfToken(String html) {
        Matcher matcher = Pattern.compile("name=\"_csrf\" value=\"([^\"]+)\"").matcher(html);
        assertThat(matcher.find()).as("login page contains a CSRF token").isTrue();
        return matcher.group(1);
    }
}
