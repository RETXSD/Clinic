package org.example.clinic.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ClinicPrincipalTest {
    @Test
    void eraseCredentialsClearsPassword() {
        ClinicPrincipal principal = new ClinicPrincipal(1, "patient@example.com", "bcrypt-hash",
                List.of(new SimpleGrantedAuthority("ROLE_PATIENT")));

        principal.eraseCredentials();

        assertThat(principal.getPassword()).isNull();
    }
}
