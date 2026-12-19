package org.example.clinic.config;

import org.example.clinic.security.AccessDeniedAuditLogger;
import org.example.clinic.service.LoginAttemptService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.server.CookieSameSiteSupplier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.AccessDeniedHandlerImpl;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.config.Customizer;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;

import java.time.Clock;
import java.time.Duration;

/**
 * SecurityConfig — Spring Security configuration.
 * Routes each role to its own dashboard after login.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {
    private static final String LOGIN_FAILURE_URL = "/login?error=true";
    private static final String REMEMBER_ME = "remember-me";
    private static final int REMEMBER_ME_SECONDS = Math.toIntExact(Duration.ofDays(3).toSeconds());

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, LoginAttemptService loginAttemptService,
                                           AccessDeniedHandler accessDeniedHandler,
                                           @Value("${clinic.security.remember-me-key:}") String rememberMeKey,
                                           @Value("${server.servlet.session.cookie.secure:false}") boolean secureCookie) throws Exception {
        http
            .csrf(csrf -> csrf.ignoringRequestMatchers("/api/midtrans/notifications"))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/", "/login", "/register", "/error/**", "/css/**", "/js/**", "/images/**", "/api/midtrans/notifications").permitAll()
                .requestMatchers("/admin/**").hasRole("ADMIN")
                .requestMatchers("/receptionist/**").hasRole("RECEPTIONIST")
                .requestMatchers("/doctor/**").hasRole("DOCTOR")
                .requestMatchers("/patient/**").hasRole("PATIENT")
                .anyRequest().authenticated()
            )
            .formLogin(form -> form
                .loginPage("/login")
                .loginProcessingUrl("/login")
                .successHandler(roleBasedSuccessHandler())
                .failureUrl(LOGIN_FAILURE_URL)
                .permitAll()
            )
            .rememberMe(remember -> {
                remember.rememberMeParameter(REMEMBER_ME)
                        .rememberMeCookieName(REMEMBER_ME)
                        .tokenValiditySeconds(REMEMBER_ME_SECONDS);
                // Spring generates a per-start key when no deployment secret is configured.
                if (!rememberMeKey.isBlank()) remember.key(rememberMeKey);
                if (secureCookie) remember.useSecureCookie(true);
            })
            .logout(logout -> logout
                .logoutUrl("/logout")
                .logoutSuccessUrl("/login?logout=true")
                .invalidateHttpSession(true)
                .deleteCookies("JSESSIONID")
                .permitAll()
            )
            .exceptionHandling(ex -> ex
                .accessDeniedHandler(accessDeniedHandler)
            )
            .sessionManagement(session -> session
                .sessionFixation(sessionFixation -> sessionFixation.changeSessionId())
            )
            .headers(headers -> {
                headers.frameOptions(frame -> frame.deny());
                headers.contentTypeOptions(Customizer.withDefaults());
                headers.referrerPolicy(referrer -> referrer.policy(
                        ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN));
                headers.permissionsPolicy(policy -> policy.policy(
                        "camera=(), microphone=(), geolocation=(), payment=()"));
                headers.httpStrictTransportSecurity(hsts -> hsts
                        .maxAgeInSeconds(31_536_000)
                        .includeSubDomains(true));
            });

        http.addFilterBefore(new LoginAttemptFilter(loginAttemptService, LOGIN_FAILURE_URL),
                UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public CookieSameSiteSupplier rememberMeSameSite() {
        return CookieSameSiteSupplier.ofLax().whenHasName(REMEMBER_ME);
    }

    @Bean
    public AccessDeniedHandler accessDeniedHandler(AccessDeniedAuditLogger auditLogger) {
        AccessDeniedHandlerImpl delegate = new AccessDeniedHandlerImpl();
        delegate.setErrorPage("/error/403");
        return (request, response, exception) -> {
            auditLogger.logUrlDenial(request, org.springframework.security.core.context.SecurityContextHolder
                    .getContext().getAuthentication());
            if ("/patient/api/chat".equals(request.getRequestURI())) {
                response.setStatus(403);
                response.setCharacterEncoding("UTF-8");
                response.setContentType("application/json");
                response.getWriter().write("{\"reply\":\"The assistant is temporarily unavailable. Please try again shortly.\","
                        + "\"urgency\":\"INFO\",\"suggestedBooking\":null}");
                return;
            }
            delegate.handle(request, response, exception);
        };
    }

    @Bean
    public Clock applicationClock() {
        return Clock.systemUTC();
    }

    /**
     * Redirect each role to its own dashboard after successful login.
     */
    @Bean
    public AuthenticationSuccessHandler roleBasedSuccessHandler() {
        return (request, response, authentication) -> response.sendRedirect(dashboardPath(authentication));
    }

    public static String dashboardPath(Authentication authentication) {
        if (authentication.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"))) return "/admin/dashboard";
        if (authentication.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_RECEPTIONIST"))) return "/receptionist/dashboard";
        if (authentication.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_DOCTOR"))) return "/doctor/dashboard";
        return "/patient/dashboard";
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }
}
