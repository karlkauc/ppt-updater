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
 * Hält die Connectoren eines Laufs (bzw. einer Serie). Je Datenquelle werden bei Bedarf bis zu
 * {@link DataSourceConfig#effectiveMaxConnections()} Verbindungen geöffnet und wiederverwendet; so viele Abfragen
 * laufen gleichzeitig, weitere warten. {@link #close()} schließt alle.
 */
public final class DataSources implements AutoCloseable {

    /** Verbindungen einer Datenquelle: freie Connectoren und eine Grenze für gleichzeitige Nutzung. */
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

    /** Standard: Connector je Art der Quelle, Passwörter aus Umgebungsvariablen oder dem Passwortspeicher. */
    public DataSources(DataSourcesConfig config) {
        this(config, Connectors.factory(com.pptupdater.core.secret.PasswordResolver.system()));
    }

    /** Mit eigener Fabrik, z. B. für Tests oder weitere Quelltypen. */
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

    /** Arbeit mit einem Connector der Datenquelle; wartet, solange alle Verbindungen belegt sind. */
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
     * Ein Connector der Datenquelle für eigene Zugriffe (z. B. Verbindungstest); er bleibt Teil des Pools und wird mit
     * {@link #close()} geschlossen. Für Abfragen {@link #query} verwenden.
     */
    public DataSourceConnector get(String id) throws QueryException {
        return withConnector(id, c -> c);
    }

    /** Vorschau mit höchstens {@code maxRows} Zeilen, siehe {@link DataSourceConnector#preview}. */
    public QueryResult preview(String sourceId, String query, Map<String, Object> parameters, int maxRows)
            throws QueryException {
        return withConnector(sourceId, c -> c.preview(query, parameters, maxRows));
    }

    /** Bricht laufende Abfragen ab (aus einem anderen Thread); weitere Abfragen schlagen fehl. */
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

    /** Führt eine Abfrage gegen die genannte Datenquelle aus (gleichzeitig aus mehreren Threads möglich). */
    public QueryResult query(String sourceId, String query, Map<String, Object> parameters) throws QueryException {
        return withConnector(sourceId, c -> c.query(query, parameters));
    }

    /** Anzahl geöffneter Connectoren einer Datenquelle (für Tests und Protokoll). */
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
