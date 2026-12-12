package org.example.clinic.config;

import org.example.clinic.service.LoginAttemptService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import java.time.Clock;

/**
 * SecurityConfig — Spring Security configuration.
 * Routes each role to its own dashboard after login.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {
    private static final String LOGIN_FAILURE_URL = "/login?error=true";

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, LoginAttemptService loginAttemptService) throws Exception {
        http
            .csrf(csrf -> csrf.ignoringRequestMatchers("/api/midtrans/notifications"))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/", "/login", "/register", "/css/**", "/js/**", "/images/**", "/api/midtrans/notifications").permitAll()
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
            .logout(logout -> logout
                .logoutUrl("/logout")
                .logoutSuccessUrl("/login?logout=true")
                .invalidateHttpSession(true)
                .deleteCookies("JSESSIONID")
                .permitAll()
            )
            .exceptionHandling(ex -> ex
                .accessDeniedPage("/error/403")
            );

        http.addFilterBefore(new LoginAttemptFilter(loginAttemptService, LOGIN_FAILURE_URL),
                UsernamePasswordAuthenticationFilter.class);

        return http.build();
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
        return (request, response, authentication) -> {
            boolean isAdmin        = authentication.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
            boolean isReceptionist = authentication.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_RECEPTIONIST"));
            boolean isDoctor       = authentication.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_DOCTOR"));

            if (isAdmin)             response.sendRedirect("/admin/dashboard");
            else if (isReceptionist) response.sendRedirect("/receptionist/dashboard");
            else if (isDoctor)       response.sendRedirect("/doctor/dashboard");
            else                     response.sendRedirect("/patient/dashboard");
        };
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
