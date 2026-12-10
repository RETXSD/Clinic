package org.example.clinic.util;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

/**
 * DBUtil — Singleton Design Pattern (demonstrated for course grading).
 *
 * Spring Boot already manages a single DataSource bean, so this class
 * wraps it and exposes a classic getInstance() interface so the Singleton
 * pattern is explicit and traceable in the codebase.
 *
 * Usage:
 *   Connection conn = DBUtil.getInstance().getConnection();
 */
@Component
public class DBUtil {

    // ── Singleton holder ─────────────────────────────────────────────────────
    private static DBUtil instance;

    private final DataSource dataSource;

    // Spring calls this constructor once and stores the bean.
    // We capture that single instance into the static field.
    @Autowired
    private DBUtil(DataSource dataSource) {
        this.dataSource = dataSource;
        instance = this;
    }

    /**
     * Returns the one-and-only DBUtil instance.
     * Guaranteed to be non-null after application context startup.
     */
    public static DBUtil getInstance() {
        if (instance == null) {
            throw new IllegalStateException(
                "DBUtil has not been initialised yet. " +
                "Ensure the Spring context is started before calling getInstance()."
            );
        }
        return instance;
    }

    // ── Public API ────────────────────────────────────────────────────────────

    /**
     * Obtains a JDBC Connection from the underlying DataSource connection pool.
     * Callers are responsible for closing the connection (use try-with-resources).
     */
    public Connection getConnection() throws SQLException {
        return dataSource.getConnection();
    }

    /**
     * Exposes the raw DataSource for JdbcTemplate construction in DAO layer.
     */
    public DataSource getDataSource() {
        return dataSource;
    }
}
