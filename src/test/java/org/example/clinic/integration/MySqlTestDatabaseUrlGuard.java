package org.example.clinic.integration;

import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;

import java.net.URI;

/** Rejects an unsafe integration-test datasource before Spring creates any beans. */
public final class MySqlTestDatabaseUrlGuard
        implements ApplicationContextInitializer<ConfigurableApplicationContext> {
    private static final String REFUSAL_MESSAGE =
            "Refusing to run: CLINIC_IT_DB_URL must point to a database whose name ends with _it";

    @Override
    public void initialize(ConfigurableApplicationContext applicationContext) {
        String jdbcUrl;
        try {
            jdbcUrl = applicationContext.getEnvironment().getProperty("spring.datasource.url");
        } catch (IllegalArgumentException unresolvedPlaceholder) {
            jdbcUrl = null;
        }
        validateJdbcUrl(jdbcUrl);
    }

    static void validateJdbcUrl(String jdbcUrl) {
        String databaseName = databaseNameFrom(jdbcUrl);
        if (databaseName == null || !databaseName.endsWith("_it")) {
            throw new IllegalStateException(REFUSAL_MESSAGE);
        }
    }

    private static String databaseNameFrom(String jdbcUrl) {
        if (jdbcUrl == null || !jdbcUrl.startsWith("jdbc:mysql://")) {
            return null;
        }
        try {
            URI uri = URI.create(jdbcUrl.substring("jdbc:".length()));
            String path = uri.getPath();
            if (path == null || path.length() < 2 || !path.startsWith("/")) {
                return null;
            }
            String databaseName = path.substring(1);
            return databaseName.isBlank() || databaseName.contains("/") ? null : databaseName;
        } catch (IllegalArgumentException malformedUrl) {
            return null;
        }
    }
}
