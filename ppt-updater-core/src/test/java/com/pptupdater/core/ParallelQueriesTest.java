package com.pptupdater.core;

import static org.assertj.core.api.Assertions.assertThat;

import com.pptupdater.core.config.ConfigLoader;
import com.pptupdater.core.config.DataSourceConfig;
import com.pptupdater.core.config.DataSourcesConfig;
import com.pptupdater.core.config.LoadedPresentation;
import com.pptupdater.core.data.DataSourceConnector;
import com.pptupdater.core.data.DataSources;
import com.pptupdater.core.data.JdbcConnector;
import com.pptupdater.core.data.QueryException;
import com.pptupdater.core.data.QueryResult;
import com.pptupdater.core.run.BindingResult;
import com.pptupdater.core.run.RunRequest;
import com.pptupdater.core.run.RunResult;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Collections;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Abfragen eines Laufs gleichzeitig, Schreiben nacheinander: gleiches Ergebnis. Geprüft wird, wie viele Abfragen je
 * Datenquelle gleichzeitig laufen, nicht die Laufzeit – die hängt von der Last des Rechners ab.
 */
class ParallelQueriesTest {

    private static final Path EXAMPLES = Path.of("..", "examples");
    private static final Map<String, String> PARAMS = Map.of("stichtag", "31.10.2026", "fundId", "F001");

    @TempDir
    Path dir;

    private String url;
    private LoadedPresentation example;
    private final List<String> executed = Collections.synchronizedList(new ArrayList<>());
    /** Je Datenquelle: gerade laufende und höchstens gleichzeitig gelaufene Abfragen. */
    private final Map<String, AtomicInteger> running = new ConcurrentHashMap<>();
    private final Map<String, AtomicInteger> maxRunning = new ConcurrentHashMap<>();

    @BeforeEach
    void setUp() throws Exception {
        // H2-Datei (nicht im Speicher), damit mehrere Verbindungen dieselben Daten sehen
        url = "jdbc:h2:file:" + dir.resolve("fonds").toAbsolutePath().toString().replace('\\', '/');
        try (var con = DriverManager.getConnection(url, "sa", ""); var st = con.createStatement()) {
            st.execute("RUNSCRIPT FROM '" + EXAMPLES.resolve("beispiel-datenbank.sql").toAbsolutePath().toString()
                    .replace('\\', '/') + "'");
        }
        example = new ConfigLoader().loadPresentation(EXAMPLES.resolve("monatsreport.json"));
    }

    /** Jede Abfrage dauert mindestens 150 ms (wie eine entfernte Datenbank); gezählt wird, wie viele gleichzeitig laufen. */
    private DataSourceConnector slow(DataSourceConfig ds) {
        JdbcConnector real = new JdbcConnector(ds, name -> null);
        AtomicInteger now = running.computeIfAbsent(ds.id(), id -> new AtomicInteger());
        AtomicInteger max = maxRunning.computeIfAbsent(ds.id(), id -> new AtomicInteger());
        return new DataSourceConnector() {
            @Override
            public QueryResult query(String query, Map<String, Object> parameters) throws QueryException {
                executed.add(query);
                max.accumulateAndGet(now.incrementAndGet(), Math::max);
                try {
                    Thread.sleep(150);
                    return real.query(query, parameters);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new QueryException("unterbrochen", e);
                } finally {
                    now.decrementAndGet();
                }
            }

            @Override
            public void cancel() {
                real.cancel();
            }

            @Override
            public void close() {
                real.close();
            }
        };
    }

    private RunResult run(int connections, Path out) throws Exception {
        executed.clear();
        running.clear();
        maxRunning.clear();
        var config = new DataSourcesConfig(List.of(
                new DataSourceConfig("fondsdaten", null, url, "sa", null, null, null, connections),
                new DataSourceConfig("risiko", null, url, "sa", null, null, null, connections),
                new DataSourceConfig("renditen", null, url, "sa", null, null, null, connections),
                new DataSourceConfig("ziele", null, url, "sa", null, null, null, connections)))
                .withLibrary(com.pptupdater.core.testsupport.ExampleLibrary.of());
        var updater = new PptUpdater(c -> new DataSources(c, this::slow),
                Clock.fixed(Instant.parse("2026-11-18T08:00:00Z"), ZoneId.of("Europe/Vienna")));
        return updater.run(new RunRequest(example, config, PARAMS, out));
    }

    private static List<String> summary(RunResult r) {
        return r.report().bindings().stream()
                .map((BindingResult b) -> b.shape() + " " + b.status() + " " + b.rows() + " " + b.messages()).toList();
    }

    private Map<String, Integer> maxConcurrent() {
        Map<String, Integer> result = new java.util.TreeMap<>();
        maxRunning.forEach((id, max) -> result.put(id, max.get()));
        return result;
    }

    @Test
    void parallelRunOverlapsQueriesAndGivesTheSameResult() throws Exception {
        RunResult sequential = run(1, dir.resolve("eins"));
        Map<String, Integer> sequentialMax = maxConcurrent();
        int sequentialQueries = executed.size();

        RunResult parallel = run(4, dir.resolve("vier"));
        Map<String, Integer> parallelMax = maxConcurrent();

        assertThat(summary(parallel)).isEqualTo(summary(sequential));
        assertThat(parallel.report().status()).isEqualTo(sequential.report().status());
        // maxConnections 1: je Datenquelle nie mehr als eine Abfrage zugleich
        assertThat(sequentialMax).containsOnlyKeys("fondsdaten", "risiko", "renditen", "ziele").allSatisfy((id, max) ->
                assertThat(max).as("nacheinander, %s", id).isEqualTo(1));
        // maxConnections 4: die Abfragen auf fondsdaten überlappen, aber höchstens 4 zugleich
        assertThat(parallelMax.get("fondsdaten")).as("parallel, fondsdaten").isBetween(2, 4);
        assertThat(parallelMax.values()).allSatisfy(max -> assertThat(max).isLessThanOrEqualTo(4));
        // ampel_status, balken_quote und txt_quote nutzen dieselbe Bibliotheks-Abfrage: sie läuft nur einmal
        assertThat(executed).filteredOn(q -> q.contains("FROM fund_status")).hasSize(1);
        assertThat(executed.size()).isLessThanOrEqualTo(sequentialQueries);
    }
}
