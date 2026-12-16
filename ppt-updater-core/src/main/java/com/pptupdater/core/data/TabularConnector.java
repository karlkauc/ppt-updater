package com.pptupdater.core.data;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.config.DataSourceConfig;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Connector for sources without a database of their own (e.g. fixed values): a {@link TableLoader} creates the data as
 * tables in an in-memory H2 database, the queries then run as for JDBC via {@link JdbcConnector}
 * (read-only SQL queries only, parameters as {@code :name}, row limit and time limit of the data source).
 *
 * <p>The database belongs to this connector only and disappears with {@link #close()}.
 */
public final class TabularConnector implements DataSourceConnector {

    /**
     * Frequent column names that would otherwise be keywords in H2 and need quotes in queries.
     */
    private static final String NON_KEYWORDS = "VALUE,YEAR,MONTH,DAY,HOUR,MINUTE,SECOND,KEY";

    private final DataSourceConfig config;
    private final TableLoader loader;
    private JdbcConnector inner;
    private H2TableWriter writer;
    private volatile boolean cancelled;

    public TabularConnector(DataSourceConfig config, TableLoader loader) {
        this.config = Objects.requireNonNull(config);
        this.loader = Objects.requireNonNull(loader);
    }

    @Override
    public QueryResult query(String query, Map<String, Object> parameters) throws QueryException {
        prepare(query, parameters);
        return inner.query(query, parameters);
    }

    @Override
    public QueryResult preview(String query, Map<String, Object> parameters, int maxRows) throws QueryException {
        prepare(query, parameters);
        return inner.preview(query, parameters, maxRows);
    }

    /** Loads the data and describes the source, e.g. "Fixed values: 2 table(s)". */
    @Override
    public String testConnection() throws QueryException {
        prepare(null, Map.of());
        if (loader instanceof RestLoader rest && rest.parameterizedEndpoints() > 0) {
            return tr("%s: %d Tabelle(n) geladen, %d Endpunkt(e) mit Parametern erst beim Lauf",
                    config.effectiveType().label(), writer.tables().size(), rest.parameterizedEndpoints());
        }
        return tr("%s: %d Tabelle(n)", config.effectiveType().label(), writer.tables().size());
    }

    @Override
    public List<TableInfo> tables(int maxTables) throws QueryException {
        prepare(null, Map.of());
        return inner.tables(maxTables);
    }

    @Override
    public void cancel() {
        cancelled = true;
        loader.cancel();
        JdbcConnector current = inner;
        if (current != null) {
            current.cancel();
        }
    }

    @Override
    public void close() {
        if (inner != null) {
            inner.close();
            inner = null;
            writer = null;
        }
    }

    private void prepare(String query, Map<String, Object> parameters) throws QueryException {
        if (cancelled) {
            throw new QueryException(JdbcConnector.cancelledMessage());
        }
        if (inner == null) {
            open();
        }
        loader.load(query, parameters, writer);
    }

    private void open() throws QueryException {
        String url = "jdbc:h2:mem:pptupdater-" + UUID.randomUUID() + ";NON_KEYWORDS=" + NON_KEYWORDS;
        Connection connection = null;
        try {
            connection = DriverManager.getConnection(url);
            writer = new H2TableWriter(connection);
            inner = new JdbcConnector(config, connection);
        } catch (SQLException e) {
            if (connection != null) {
                try {
                    connection.close();
                } catch (SQLException ignored) {
                    // the connection was not usable anyway
                }
            }
            throw new QueryException(tr("Datenquelle '%s' konnte nicht geöffnet werden: %s", config.id(),
                    e.getMessage()), e);
        }
    }
}
