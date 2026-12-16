package com.pptupdater.core.data;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.config.DataSourceConfig;
import com.pptupdater.core.config.JdbcUrls;
import com.pptupdater.core.secret.PasswordResolver;
import com.pptupdater.core.sql.NamedParameterSql;
import com.pptupdater.core.sql.ReadOnlySql;
import java.io.IOException;
import java.io.Reader;
import java.sql.Clob;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Connector for relational databases via JDBC (Oracle, PostgreSQL, H2 in tests).
 *
 * <p>Security: parameters are bound exclusively via {@link PreparedStatement}.
 * The connection is read-only, autocommit is off and everything is rolled back at the end. In addition
 * only single read-only queries are accepted ({@link ReadOnlySql}) and JDBC URLs are checked
 * ({@link JdbcUrls}). The actual protection remains a database user with read permissions only.
 *
 * <p>Limits: at most {@link DataSourceConfig#effectiveMaxRows()} rows per query, time limit for
 * query and connecting. A running query can be cancelled with {@link #cancel()} from another
 * thread.
 */
public final class JdbcConnector implements DataSourceConnector {

    private static final Logger LOG = LoggerFactory.getLogger(JdbcConnector.class);

    /** Rows the driver fetches per round trip (Oracle fetches only 10 otherwise). */
    private static final int FETCH_SIZE = 500;

    private final DataSourceConfig config;
    private final PasswordResolver passwords;
    private Connection connection;
    private volatile PreparedStatement running;
    private volatile boolean cancelled;

    /** Password from an environment variable or the password store of the system. */
    public JdbcConnector(DataSourceConfig config) {
        this(config, PasswordResolver.system());
    }

    /** Environment variables only (e.g. for tests). */
    public JdbcConnector(DataSourceConfig config, Function<String, String> environment) {
        this(config, PasswordResolver.environmentOnly(environment));
    }

    public JdbcConnector(DataSourceConfig config, PasswordResolver passwords) {
        this.config = Objects.requireNonNull(config);
        this.passwords = Objects.requireNonNull(passwords);
    }

    /**
     * With an already open connection (e.g. in-memory H2 with loaded data); {@link #close()} closes it.
     * Autocommit is switched off.
     */
    JdbcConnector(DataSourceConfig config, Connection connection) throws SQLException {
        this(config, PasswordResolver.environmentOnly(name -> null));
        connection.setAutoCommit(false);
        this.connection = connection;
    }

    @Override
    public QueryResult query(String query, Map<String, Object> parameters) throws QueryException {
        return execute(query, parameters, config.effectiveMaxRows(), true);
    }

    @Override
    public QueryResult preview(String query, Map<String, Object> parameters, int maxRows) throws QueryException {
        return execute(query, parameters, Math.min(maxRows, config.effectiveMaxRows()), false);
    }

    /** Cancels the running query (from another thread); further queries fail. */
    @Override
    public void cancel() {
        cancelled = true;
        PreparedStatement stmt = running;
        if (stmt != null) {
            try {
                stmt.cancel();
            } catch (SQLException e) {
                LOG.debug("Abbruch der Abfrage auf {} fehlgeschlagen", config.id(), e);
            }
        }
    }

    /**
     * @param limit       maximum number of rows
     * @param failOnLimit {@code true}: more rows are an error; {@code false}: the result is truncated
     */
    private QueryResult execute(String query, Map<String, Object> parameters, int limit, boolean failOnLimit)
            throws QueryException {
        var problem = ReadOnlySql.check(query);
        if (problem.isPresent()) {
            throw new QueryException(problem.get());
        }
        NamedParameterSql sql = NamedParameterSql.parse(query);
        for (String name : sql.parameterNames()) {
            if (!parameters.containsKey(name) || parameters.get(name) == null) {
                throw new QueryException(tr("Kein Wert für Parameter :%s", name));
            }
        }

        long start = System.nanoTime();
        checkCancelled();
        try (PreparedStatement stmt = connection().prepareStatement(sql.jdbcSql())) {
            stmt.setQueryTimeout(config.effectiveQueryTimeoutSeconds());
            // fetch one row more to detect an overflow
            stmt.setMaxRows(limit == Integer.MAX_VALUE ? 0 : limit + 1);
            stmt.setFetchSize(Math.min(FETCH_SIZE, limit + 1));
            int index = 1;
            for (String name : sql.parameterOrder()) {
                bind(stmt, index++, parameters.get(name));
            }
            running = stmt;
            checkCancelled();
            try (ResultSet rs = stmt.executeQuery()) {
                QueryResult result = read(rs, limit);
                if (result.rowCount() > limit) {
                    if (failOnLimit) {
                        throw new QueryException(tr("Abfrage liefert mehr als %s Zeilen (Grenze 'maxRows' der Datenquelle '%s')",
                                String.format(com.pptupdater.core.i18n.I18n.english() ? Locale.ENGLISH : Locale.GERMANY, "%,d", limit), config.id()));
                    }
                    result = new QueryResult(result.columns(), result.rows().subList(0, limit));
                }
                LOG.debug("Datenquelle {}: {} in {} ms", config.id(), result.summary(),
                        (System.nanoTime() - start) / 1_000_000);
                return result;
            }
        } catch (SQLException e) {
            // PostgreSQL rejects all further queries of the transaction after an error
            rollbackQuietly();
            checkCancelled();
            throw new QueryException(describe(e), e);
        } finally {
            running = null;
        }
    }

    private void rollbackQuietly() {
        if (connection != null) {
            try {
                connection.rollback();
            } catch (SQLException e) {
                LOG.debug("Rollback für {} fehlgeschlagen", config.id(), e);
            }
        }
    }

    private void checkCancelled() throws QueryException {
        if (cancelled) {
            throw new QueryException(cancelledMessage());
        }
    }

    /** Message of a cancelled query in the chosen language. */
    public static String cancelledMessage() {
        return tr("Abfrage abgebrochen");
    }

    /**
     * Checks the connection (F7): connects, checks validity and returns the database product and
     * version, e.g. "PostgreSQL 16.2".
     *
     * @throws QueryException with an understandable message if no connection can be made
     */
    @Override
    public String testConnection() throws QueryException {
        Connection con = connection();
        try {
            if (!con.isValid(config.effectiveQueryTimeoutSeconds())) {
                throw new QueryException(tr("Verbindung zu Datenquelle '%s' ist nicht gültig", config.id()));
            }
            var meta = con.getMetaData();
            return meta.getDatabaseProductName() + " " + meta.getDatabaseProductVersion();
        } catch (SQLException e) {
            throw new QueryException(describe(e), e);
        }
    }

    /**
     * Tables and views of the current schema with their columns, alphabetical; at most
     * {@code maxTables} tables.
     *
     * @throws QueryException if the metadata cannot be read
     */
    @Override
    public List<TableInfo> tables(int maxTables) throws QueryException {
        try {
            Connection con = connection();
            var meta = con.getMetaData();
            String schema = con.getSchema();
            if (schema == null && meta.getUserName() != null && meta.getDatabaseProductName().toLowerCase(Locale.ROOT)
                    .contains("oracle")) {
                schema = meta.getUserName().toUpperCase(Locale.ROOT);
            }
            java.util.Map<String, List<String>> columns = new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            try (ResultSet rs = meta.getTables(con.getCatalog(), schema, "%", new String[] {"TABLE", "VIEW"})) {
                while (rs.next() && columns.size() < maxTables) {
                    columns.put(rs.getString("TABLE_NAME"), new ArrayList<>());
                }
            }
            try (ResultSet rs = meta.getColumns(con.getCatalog(), schema, "%", "%")) {
                while (rs.next()) {
                    List<String> list = columns.get(rs.getString("TABLE_NAME"));
                    if (list != null) {
                        list.add(rs.getString("COLUMN_NAME"));
                    }
                }
            }
            List<TableInfo> result = new ArrayList<>();
            columns.forEach((name, cols) -> result.add(new TableInfo(name, List.copyOf(cols))));
            return result;
        } catch (SQLException e) {
            throw new QueryException(tr("Tabellen nicht lesbar: %s", describe(e)), e);
        }
    }

    @Override
    public void close() {
        if (connection == null) {
            return;
        }
        try {
            connection.rollback();
        } catch (SQLException e) {
            LOG.debug("Rollback für {} fehlgeschlagen", config.id(), e);
        }
        try {
            connection.close();
        } catch (SQLException e) {
            LOG.warn("Verbindung zu {} konnte nicht geschlossen werden: {}", config.id(), e.getMessage());
        } finally {
            connection = null;
        }
    }

    /** Opens the connection on first access and keeps it open for further queries. */
    private Connection connection() throws QueryException {
        if (connection != null) {
            return connection;
        }
        var urlProblem = JdbcUrls.check(config.jdbcUrl());
        if (urlProblem.isPresent()) {
            throw new QueryException(tr("Datenquelle '%s': %s", config.id(), urlProblem.get()));
        }
        Properties props = new Properties();
        if (config.user() != null) {
            props.setProperty("user", config.user());
        }
        passwords.password(config).ifPresent(password -> props.setProperty("password", password));
        try {
            // applies globally to DriverManager; Oracle and PostgreSQL use the value when connecting
            DriverManager.setLoginTimeout(config.effectiveQueryTimeoutSeconds());
            Connection con = DriverManager.getConnection(config.jdbcUrl(), props);
            setReadOnly(con);
            con.setAutoCommit(false);
            connection = con;
            return con;
        } catch (SQLException e) {
            throw new QueryException(tr("Verbindung zu Datenquelle '%s' fehlgeschlagen: %s", config.id(),
                    describe(e)), e);
        }
    }

    /**
     * Switches the connection to read-only. Some drivers (e.g. DuckDB) cannot do that afterwards; then
     * the read-only check of the queries ({@link ReadOnlySql}), the rollback and the permissions of the
     * database user remain.
     */
    private void setReadOnly(Connection con) {
        try {
            con.setReadOnly(true);
        } catch (SQLException e) {
            LOG.info("Datenquelle {}: Treiber unterstützt keine schreibgeschützte Verbindung ({}); es gelten die"
                    + " Nur-Lese-Prüfung der Abfragen und die Rechte des Datenbankbenutzers", config.id(),
                    e.getMessage());
        }
    }

    private static void bind(PreparedStatement stmt, int index, Object value) throws SQLException {
        switch (value) {
            case String s -> stmt.setString(index, s);
            case LocalDate d -> stmt.setObject(index, d);
            case LocalDateTime dt -> stmt.setObject(index, dt);
            default -> stmt.setObject(index, value);
        }
    }

    /** Reads at most {@code limit + 1} rows (even if the driver ignores {@code setMaxRows}). */
    private static QueryResult read(ResultSet rs, int limit) throws SQLException {
        ResultSetMetaData meta = rs.getMetaData();
        int count = meta.getColumnCount();
        List<String> columns = new ArrayList<>(count);
        for (int i = 1; i <= count; i++) {
            columns.add(meta.getColumnLabel(i));
        }
        List<List<Object>> rows = new ArrayList<>();
        while (rows.size() <= limit && rs.next()) {
            List<Object> row = new ArrayList<>(count);
            for (int i = 1; i <= count; i++) {
                row.add(readValue(rs, i, meta.getColumnType(i)));
            }
            rows.add(row);
        }
        return new QueryResult(columns, rows);
    }

    /** Normalizes the driver-specific types. */
    private static Object readValue(ResultSet rs, int i, int sqlType) throws SQLException {
        Object value = switch (sqlType) {
            case Types.DATE -> rs.getObject(i, LocalDate.class);
            case Types.TIMESTAMP -> rs.getObject(i, LocalDateTime.class);
            case Types.TIMESTAMP_WITH_TIMEZONE -> rs.getObject(i, OffsetDateTime.class);
            case Types.CLOB, Types.NCLOB -> readClob(rs.getClob(i));
            // read binary data (e.g. images) right away; Blob objects are only valid while the connection is open
            case Types.BLOB, Types.BINARY, Types.VARBINARY, Types.LONGVARBINARY -> rs.getBytes(i);
            case Types.CHAR, Types.NCHAR -> {
                String s = rs.getString(i);
                yield s == null ? null : s.stripTrailing();
            }
            default -> rs.getObject(i);
        };
        return rs.wasNull() ? null : value;
    }

    /** Reads a CLOB as a stream (also beyond 2 GB without overflow when converting the length). */
    private static String readClob(Clob clob) throws SQLException {
        if (clob == null) {
            return null;
        }
        try (Reader reader = clob.getCharacterStream()) {
            StringBuilder out = new StringBuilder();
            char[] buffer = new char[8192];
            for (int n; (n = reader.read(buffer)) > 0; ) {
                out.append(buffer, 0, n);
            }
            return out.toString();
        } catch (IOException e) {
            throw new SQLException(tr("CLOB nicht lesbar: %s", e.getMessage()), e);
        } finally {
            clob.free();
        }
    }

    private static String describe(SQLException e) {
        String msg = JdbcUrls.maskPasswords(e.getMessage());
        if ("08001".equals(e.getSQLState()) && msg != null && msg.toLowerCase(Locale.ROOT).contains("suitable driver")) {
            return tr("Kein JDBC-Treiber für diese URL gefunden");
        }
        if (e.getSQLState() != null && e.getSQLState().startsWith("HYT")) {
            return tr("Zeitüberschreitung der Abfrage: %s", msg);
        }
        return msg;
    }
}
