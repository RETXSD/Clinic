package org.example.clinic.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.example.clinic.entity.Role;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ClinicPrincipalTest {
    @Test
    void authoritiesIncludeRoleAndRolePermissionsAndEraseCredentialsStillWorks() {
        ClinicPrincipal principal = new ClinicPrincipal(1, "patient@example.com", "bcrypt-hash",
                List.of(new SimpleGrantedAuthority("ROLE_PATIENT")));

        assertThat(principal.getAuthorities())
                .extracting("authority")
                .contains("ROLE_PATIENT", "PERM_APPOINTMENT_BOOK", "PERM_PAYMENT_OWN", "PERM_ASSISTANT_USE")
                .doesNotContain("PERM_USER_MANAGE", "PERM_RECORD_WRITE_ASSIGNED");

        principal.eraseCredentials();

        assertThat(principal.getPassword()).isNull();
    }
}
