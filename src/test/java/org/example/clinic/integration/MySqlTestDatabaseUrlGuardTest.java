package org.example.clinic.integration;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MySqlTestDatabaseUrlGuardTest {
    @Test
    void acceptsItDatabaseWithPortAndWithoutPortAndWithQueryString() {
        assertThatCode(() -> MySqlTestDatabaseUrlGuard.validateJdbcUrl(
                "jdbc:mysql://localhost:3307/clinic_it")).doesNotThrowAnyException();
        assertThatCode(() -> MySqlTestDatabaseUrlGuard.validateJdbcUrl(
                "jdbc:mysql://localhost/clinic_it?useSSL=false&serverTimezone=UTC"))
                .doesNotThrowAnyException();
    }

    @Test
    void rejectsDatabaseNamesThatDoNotEndExactlyWithItSuffix() {
        assertRejected("jdbc:mysql://localhost/clinic");
        assertRejected("jdbc:mysql://localhost/clinic_it_backup");
    }

    @Test
    void rejectsEmptyOrMissingUrl() {
        assertRejected("");
        assertRejected(null);
    }

    private void assertRejected(String jdbcUrl) {
        assertThatThrownBy(() -> MySqlTestDatabaseUrlGuard.validateJdbcUrl(jdbcUrl))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Refusing to run: CLINIC_IT_DB_URL must point to a database whose name ends with _it");
    }
}
