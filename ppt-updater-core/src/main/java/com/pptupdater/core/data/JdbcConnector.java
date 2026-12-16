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
 * Connector für relationale Datenbanken über JDBC (Oracle, PostgreSQL, im Test H2).
 *
 * <p>Sicherheit: Parameter werden ausschließlich über {@link PreparedStatement} gebunden.
 * Die Verbindung ist read-only, Autocommit ist aus und am Ende wird zurückgerollt. Zusätzlich
 * werden nur einzelne lesende Abfragen akzeptiert ({@link ReadOnlySql}) und JDBC-URLs geprüft
 * ({@link JdbcUrls}). Der eigentliche Schutz bleibt ein Datenbankbenutzer, der nur Leserechte hat.
 *
 * <p>Grenzen: höchstens {@link DataSourceConfig#effectiveMaxRows()} Zeilen je Abfrage, Zeitlimit für
 * Abfrage und Verbindungsaufbau. Eine laufende Abfrage lässt sich mit {@link #cancel()} aus einem
 * anderen Thread abbrechen.
 */
public final class JdbcConnector implements DataSourceConnector {

    private static final Logger LOG = LoggerFactory.getLogger(JdbcConnector.class);

    /** Zeilen, die der Treiber je Rundreise holt (Oracle holt sonst nur 10). */
    private static final int FETCH_SIZE = 500;

    private final DataSourceConfig config;
    private final PasswordResolver passwords;
    private Connection connection;
    private volatile PreparedStatement running;
    private volatile boolean cancelled;

    /** Passwort aus Umgebungsvariable oder Passwortspeicher des Systems. */
    public JdbcConnector(DataSourceConfig config) {
        this(config, PasswordResolver.system());
    }

    /** Nur Umgebungsvariablen (z. B. für Tests). */
    public JdbcConnector(DataSourceConfig config, Function<String, String> environment) {
        this(config, PasswordResolver.environmentOnly(environment));
    }

    public JdbcConnector(DataSourceConfig config, PasswordResolver passwords) {
        this.config = Objects.requireNonNull(config);
        this.passwords = Objects.requireNonNull(passwords);
    }

    /**
     * Mit bereits geöffneter Verbindung (z. B. H2 im Speicher mit geladenen Daten); {@link #close()} schließt sie.
     * Autocommit wird ausgeschaltet.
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

    /** Bricht die laufende Abfrage ab (aus einem anderen Thread); weitere Abfragen schlagen fehl. */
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
     * @param limit       Höchstzahl Zeilen
     * @param failOnLimit {@code true}: mehr Zeilen sind ein Fehler; {@code false}: Ergebnis wird gekürzt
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
            // eine Zeile mehr holen, um eine Überschreitung zu erkennen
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
            // PostgreSQL verwirft nach einem Fehler alle weiteren Abfragen der Transaktion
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

    /** Meldung einer abgebrochenen Abfrage in der gewählten Sprache. */
    public static String cancelledMessage() {
        return tr("Abfrage abgebrochen");
    }

    /**
     * Prüft die Verbindung (F7): verbindet, fragt die Gültigkeit ab und liefert Datenbankprodukt und
     * Version, z. B. „PostgreSQL 16.2“.
     *
     * @throws QueryException mit verständlicher Meldung, wenn keine Verbindung zustande kommt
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
     * Tabellen und Sichten des aktuellen Schemas mit ihren Spalten, alphabetisch; höchstens
     * {@code maxTables} Tabellen.
     *
     * @throws QueryException wenn die Metadaten nicht lesbar sind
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

    /** Öffnet die Verbindung beim ersten Zugriff und hält sie für weitere Abfragen offen. */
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
            // gilt global für DriverManager; Oracle und PostgreSQL beachten den Wert beim Verbindungsaufbau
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
     * Schaltet die Verbindung schreibgeschützt. Manche Treiber (z. B. DuckDB) können das nicht nachträglich; dann
     * bleiben die Nur-Lese-Prüfung der Abfragen ({@link ReadOnlySql}), das Zurückrollen und die Rechte des
     * Datenbankbenutzers.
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

    /** Liest höchstens {@code limit + 1} Zeilen (auch wenn der Treiber {@code setMaxRows} nicht beachtet). */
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

    /** Vereinheitlicht die treiberspezifischen Typen. */
    private static Object readValue(ResultSet rs, int i, int sqlType) throws SQLException {
        Object value = switch (sqlType) {
            case Types.DATE -> rs.getObject(i, LocalDate.class);
            case Types.TIMESTAMP -> rs.getObject(i, LocalDateTime.class);
            case Types.TIMESTAMP_WITH_TIMEZONE -> rs.getObject(i, OffsetDateTime.class);
            case Types.CLOB, Types.NCLOB -> readClob(rs.getClob(i));
            // Binärdaten (z. B. Bilder) sofort lesen; Blob-Objekte gelten nur bei offener Verbindung
            case Types.BLOB, Types.BINARY, Types.VARBINARY, Types.LONGVARBINARY -> rs.getBytes(i);
            case Types.CHAR, Types.NCHAR -> {
                String s = rs.getString(i);
                yield s == null ? null : s.stripTrailing();
            }
            default -> rs.getObject(i);
        };
        return rs.wasNull() ? null : value;
    }

    /** Liest einen CLOB als Strom (auch über 2 GB Länge ohne Überlauf beim Umwandeln der Länge). */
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
