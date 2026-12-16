package com.pptupdater.core.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pptupdater.core.config.DataSourceConfig;
import com.pptupdater.core.config.DataSourcesConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** Verbindungen je Datenquelle: Grenze für gleichzeitige Abfragen, Wiederverwendung, Abbruch. */
class DataSourcesTest {

    /** Connector, der jede Abfrage kurz aufhält und mitzählt, wie viele gleichzeitig laufen. */
    private static final class SlowConnector implements DataSourceConnector {
        static final AtomicInteger RUNNING = new AtomicInteger();
        static final AtomicInteger PEAK = new AtomicInteger();
        volatile boolean cancelled;

        @Override
        public QueryResult query(String query, Map<String, Object> parameters) throws QueryException {
            int now = RUNNING.incrementAndGet();
            PEAK.accumulateAndGet(now, Math::max);
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                RUNNING.decrementAndGet();
            }
            if (cancelled) {
                throw new QueryException("abgebrochen");
            }
            return new QueryResult(List.of("x"), List.of(List.of(query)));
        }

        @Override
        public void cancel() {
            cancelled = true;
        }

        @Override
        public void close() {
        }
    }

    private static DataSourcesConfig config(Integer maxConnections, String url) {
        return new DataSourcesConfig(List.of(new DataSourceConfig("db", null, url, null, null, null, null,
                maxConnections)));
    }

    private int peakOfTenParallelQueries(DataSources sources) throws Exception {
        SlowConnector.PEAK.set(0);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<QueryResult>> futures = new ArrayList<>();
            for (int i = 0; i < 10; i++) {
                String sql = "SELECT " + i;
                futures.add(pool.submit(() -> sources.query("db", sql, Map.of())));
            }
            for (int i = 0; i < 10; i++) {
                assertThat(futures.get(i).get().rows()).containsExactly(List.of("SELECT " + i));
            }
        }
        return SlowConnector.PEAK.get();
    }

    @Test
    void runsAtMostMaxConnectionsQueriesAtOnceAndReusesConnectors() throws Exception {
        List<SlowConnector> created = new ArrayList<>();
        try (var sources = new DataSources(config(3, "jdbc:postgresql://host/db"), ds -> {
            synchronized (created) {
                var c = new SlowConnector();
                created.add(c);
                return c;
            }
        })) {
            assertThat(peakOfTenParallelQueries(sources)).isEqualTo(3);
            assertThat(created).hasSize(3);
            assertThat(sources.connectorCount("db")).isEqualTo(3);
        }
    }

    @Test
    void defaultIsFourConnectionsButOneForH2InMemoryOrInit() throws Exception {
        try (var sources = new DataSources(config(null, "jdbc:h2:file:./daten"), ds -> new SlowConnector())) {
            assertThat(peakOfTenParallelQueries(sources)).isEqualTo(4);
        }
        try (var sources = new DataSources(config(8, "jdbc:h2:mem:demo;INIT=RUNSCRIPT FROM 'x.sql'"),
                ds -> new SlowConnector())) {
            assertThat(peakOfTenParallelQueries(sources)).isEqualTo(1);
        }
        try (var sources = new DataSources(config(1, "jdbc:postgresql://host/db"), ds -> new SlowConnector())) {
            assertThat(peakOfTenParallelQueries(sources)).as("1 = nacheinander").isEqualTo(1);
        }
    }

    @Test
    void cancelReachesAllConnectorsAndBlocksFurtherQueries() throws Exception {
        List<SlowConnector> created = new ArrayList<>();
        try (var sources = new DataSources(config(2, "jdbc:postgresql://host/db"), ds -> {
            synchronized (created) {
                var c = new SlowConnector();
                created.add(c);
                return c;
            }
        })) {
            peakOfTenParallelQueries(sources);
            sources.cancel();
            assertThat(created).hasSize(2).allMatch(c -> c.cancelled);
            assertThatThrownBy(() -> sources.query("db", "SELECT 1", Map.of())).isInstanceOf(QueryException.class);
        }
    }
}
