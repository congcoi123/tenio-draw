package com.tenio.draw.server.persistence;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import javax.sql.DataSource;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Manages the HikariCP JDBC connection pool and runs versioned SQL schema migrations.
 *
 * <p>Uses standard ANSI/MySQL-compatible SQL so switching from embedded H2 to MySQL
 * requires only updating JDBC URL, username, password, and driver class in configuration.
 */
public final class DatabaseManager implements AutoCloseable {

    private static final String[] MIGRATIONS = {
            "V1__init_schema.sql"
    };

    private final HikariDataSource dataSource;

    /**
     * Initializes the connection pool and applies any pending SQL migrations.
     *
     * @param jdbcUrl  JDBC connection string (e.g., H2 file/mem or MySQL URL)
     * @param username database username
     * @param password database password
     */
    public DatabaseManager(String jdbcUrl, String username, String password) {
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(jdbcUrl);
        config.setUsername(username);
        config.setPassword(password);
        config.setMaximumPoolSize(6);
        config.setMinimumIdle(1);
        config.setPoolName("tenio-draw-db-pool");
        config.setConnectionTimeout(10_000L);
        this.dataSource = new HikariDataSource(config);
        migrate();
    }

    private static String stripComments(String sql) {
        StringBuilder sb = new StringBuilder();
        for (String line : sql.split("\n")) {
            String trimmed = line.trim();
            if (!trimmed.startsWith("--")) {
                sb.append(line).append('\n');
            }
        }
        return sb.toString();
    }

    private static String loadResource(String path) throws IOException {
        try (InputStream in = DatabaseManager.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IOException("Migration script not found on classpath: " + path);
            }
            StringBuilder sb = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line).append('\n');
                }
            }
            return sb.toString();
        }
    }

    /**
     * Returns the underlying JDBC {@link DataSource}.
     */
    public DataSource getDataSource() {
        return dataSource;
    }

    private void migrate() {
        try (Connection conn = dataSource.getConnection()) {
            ensureSchemaVersionTable(conn);
            for (int i = 0; i < MIGRATIONS.length; i++) {
                int version = i + 1;
                if (!isMigrationApplied(conn, version)) {
                    applyMigration(conn, version, MIGRATIONS[i]);
                }
            }
        } catch (SQLException | IOException exception) {
            throw new IllegalStateException("Database schema migration failed", exception);
        }
    }

    private void ensureSchemaVersionTable(Connection conn) throws SQLException {
        try (Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE TABLE IF NOT EXISTS schema_version ("
                            + "version INT PRIMARY KEY, "
                            + "script VARCHAR(128) NOT NULL, "
                            + "applied_at BIGINT NOT NULL)");
        }
    }

    private boolean isMigrationApplied(Connection conn, int version) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT 1 FROM schema_version WHERE version = ?")) {
            ps.setInt(1, version);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    private void applyMigration(Connection conn, int version, String scriptName) throws SQLException, IOException {
        String sql = loadResource("/db/migration/" + scriptName);
        boolean prevAutoCommit = conn.getAutoCommit();
        conn.setAutoCommit(false);
        try {
            for (String rawStatement : sql.split(";")) {
                String statement = stripComments(rawStatement).trim();
                if (!statement.isEmpty()) {
                    try (Statement stmt = conn.createStatement()) {
                        stmt.execute(statement);
                    }
                }
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO schema_version (version, script, applied_at) VALUES (?, ?, ?)")) {
                ps.setInt(1, version);
                ps.setString(2, scriptName);
                ps.setLong(3, System.currentTimeMillis());
                ps.executeUpdate();
            }
            conn.commit();
        } catch (SQLException exception) {
            conn.rollback();
            throw exception;
        } finally {
            conn.setAutoCommit(prevAutoCommit);
        }
    }

    @Override
    public void close() {
        dataSource.close();
    }
}
