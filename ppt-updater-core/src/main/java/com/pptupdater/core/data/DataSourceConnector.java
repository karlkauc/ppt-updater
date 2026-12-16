package com.pptupdater.core.data;

import static com.pptupdater.core.i18n.I18n.tr;

import java.util.List;
import java.util.Map;

/**
 * Common interface of all data sources. Returns rows and columns for a query.
 * A connector may keep a connection open over several queries of a run and
 * releases it in {@link #close()}.
 */
public interface DataSourceConnector extends AutoCloseable {

    /**
     * Runs a read-only query.
     *
     * @param query      query with parameters as {@code :name}
     * @param parameters values of the run parameters (String, LocalDate, Number)
     */
    QueryResult query(String query, Map<String, Object> parameters) throws QueryException;

    /**
     * Preview: like {@link #query}, but returns at most {@code maxRows} rows without an error
     * if the query would have more (e.g. "Test query").
     */
    default QueryResult preview(String query, Map<String, Object> parameters, int maxRows) throws QueryException {
        QueryResult all = query(query, parameters);
        return all.rowCount() <= maxRows ? all : new QueryResult(all.columns(), all.rows().subList(0, maxRows));
    }

    /**
     * Checks the connection (F7) and returns a short description of the source, e.g. "PostgreSQL 16.2".
     *
     * @throws QueryException with an understandable message if the source cannot be reached
     */
    default String testConnection() throws QueryException {
        throw new QueryException(tr("Verbindungstest wird von dieser Datenquelle nicht unterstützt"));
    }

    /**
     * Tables with their columns for the selection while writing queries, alphabetical; at most
     * {@code maxTables} tables.
     */
    default List<TableInfo> tables(int maxTables) throws QueryException {
        return List.of();
    }

    /** Cancels a running query; may be called from another thread. */
    default void cancel() {
    }

    @Override
    void close();
}
