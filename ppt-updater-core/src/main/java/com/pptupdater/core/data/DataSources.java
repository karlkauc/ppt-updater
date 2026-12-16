package com.pptupdater.core.data;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.config.DataSourceConfig;
import com.pptupdater.core.config.DataSourcesConfig;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * Holds the connectors of a run (or a series). Per data source up to
 * {@link DataSourceConfig#effectiveMaxConnections()} connections are opened when needed and reused; that many queries
 * run at the same time, further ones wait. {@link #close()} closes all.
 */
public final class DataSources implements AutoCloseable {

    /** Connections of a data source: free connectors and a limit for concurrent use. */
    private static final class Pool {
        final DataSourceConfig config;
        final java.util.concurrent.Semaphore permits;
        final java.util.ArrayDeque<DataSourceConnector> idle = new java.util.ArrayDeque<>();
        final List<DataSourceConnector> all = new java.util.ArrayList<>();

        Pool(DataSourceConfig config) {
            this.config = config;
            this.permits = new java.util.concurrent.Semaphore(config.effectiveMaxConnections(), true);
        }
    }

    private final DataSourcesConfig config;
    private final Function<DataSourceConfig, DataSourceConnector> factory;
    private final Map<String, Pool> pools = new LinkedHashMap<>();
    private volatile boolean cancelled;

    /** Default: connector per kind of source, passwords from environment variables or the password store. */
    public DataSources(DataSourcesConfig config) {
        this(config, Connectors.factory(com.pptupdater.core.secret.PasswordResolver.system()));
    }

    /** With an own factory, e.g. for tests or further source types. */
    public DataSources(DataSourcesConfig config, Function<DataSourceConfig, DataSourceConnector> factory) {
        this.config = Objects.requireNonNull(config);
        this.factory = Objects.requireNonNull(factory);
    }

    private synchronized Pool pool(String id) throws QueryException {
        if (cancelled) {
            throw new QueryException(JdbcConnector.cancelledMessage());
        }
        Pool pool = pools.get(id);
        if (pool == null) {
            DataSourceConfig ds = config.resolved(id)
                    .orElseThrow(() -> new QueryException(tr("Datenquelle '%s' ist nicht definiert", id)));
            pool = new Pool(ds);
            pools.put(id, pool);
        }
        return pool;
    }

    /** Work with a connector of the data source; waits while all connections are in use. */
    private <T> T withConnector(String id, QueryWork<T> work) throws QueryException {
        Pool pool = pool(id);
        try {
            pool.permits.acquire();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new QueryException(JdbcConnector.cancelledMessage());
        }
        DataSourceConnector connector = null;
        try {
            synchronized (this) {
                if (cancelled) {
                    throw new QueryException(JdbcConnector.cancelledMessage());
                }
                connector = pool.idle.pollFirst();
                if (connector == null) {
                    connector = factory.apply(pool.config);
                    pool.all.add(connector);
                }
            }
            return work.run(connector);
        } finally {
            if (connector != null) {
                synchronized (this) {
                    pool.idle.addFirst(connector);
                }
            }
            pool.permits.release();
        }
    }

    @FunctionalInterface
    private interface QueryWork<T> {
        T run(DataSourceConnector connector) throws QueryException;
    }

    /**
     * A connector of the data source for own access (e.g. connection test); it stays part of the pool and is
     * closed by {@link #close()}. Use {@link #query} for queries.
     */
    public DataSourceConnector get(String id) throws QueryException {
        return withConnector(id, c -> c);
    }

    /** Preview with at most {@code maxRows} rows, see {@link DataSourceConnector#preview}. */
    public QueryResult preview(String sourceId, String query, Map<String, Object> parameters, int maxRows)
            throws QueryException {
        return withConnector(sourceId, c -> c.preview(query, parameters, maxRows));
    }

    /** Cancels running queries (from another thread); further queries fail. */
    public void cancel() {
        cancelled = true;
        List<DataSourceConnector> connectors = new java.util.ArrayList<>();
        synchronized (this) {
            pools.values().forEach(p -> connectors.addAll(p.all));
        }
        connectors.forEach(DataSourceConnector::cancel);
    }

    public boolean isCancelled() {
        return cancelled;
    }

    /** Runs a query against the named data source (possible from several threads at the same time). */
    public QueryResult query(String sourceId, String query, Map<String, Object> parameters) throws QueryException {
        return withConnector(sourceId, c -> c.query(query, parameters));
    }

    /** Number of open connectors of a data source (for tests and the report). */
    public synchronized int connectorCount(String id) {
        Pool pool = pools.get(id);
        return pool == null ? 0 : pool.all.size();
    }

    @Override
    public synchronized void close() {
        pools.values().forEach(p -> p.all.forEach(DataSourceConnector::close));
        pools.clear();
    }
}
