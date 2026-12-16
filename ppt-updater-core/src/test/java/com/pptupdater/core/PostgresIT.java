package com.pptupdater.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pptupdater.core.config.ConfigLoader;
import com.pptupdater.core.config.DataSourceConfig;
import com.pptupdater.core.config.DataSourcesConfig;
import com.pptupdater.core.data.DataSources;
import com.pptupdater.core.data.JdbcConnector;
import com.pptupdater.core.data.QueryException;
import com.pptupdater.core.run.BindingStatus;
import com.pptupdater.core.run.RunRequest;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;

/**
 * Integrationstest gegen eine echte PostgreSQL-Datenbank. Läuft nur, wenn {@code PPT_TEST_POSTGRES_URL},
 * {@code PPT_TEST_POSTGRES_USER} und {@code PPT_TEST_POSTGRES_PASSWORD} gesetzt sind, z. B. über
 * {@code scripts/postgres-test.sh} (Container nur auf 127.0.0.1, Zufallspasswort).
 */
@EnabledIfEnvironmentVariable(named = "PPT_TEST_POSTGRES_URL", matches = "jdbc:postgresql:.+")
class PostgresIT {

    private static final Path EXAMPLES = Path.of("..", "examples");
    private static final String URL = System.getenv("PPT_TEST_POSTGRES_URL");
    private static final String USER = System.getenv("PPT_TEST_POSTGRES_USER");

    @TempDir
    Path out;

    private static DataSourceConfig config(String id) {
        return new DataSourceConfig(id, null, URL, USER, "PPT_TEST_POSTGRES_PASSWORD", 5);
    }

    private static JdbcConnector connector() {
        return new JdbcConnector(config("pg"), System::getenv);
    }

    /** Beispieldaten (H2-Syntax, laut Kommentar auch für PostgreSQL) frisch einspielen. */
    @BeforeAll
    static void loadExampleData() throws Exception {
        String script = Files.readString(EXAMPLES.resolve("beispiel-datenbank.sql"));
        try (var con = DriverManager.getConnection(URL, USER, System.getenv("PPT_TEST_POSTGRES_PASSWORD"));
             var st = con.createStatement()) {
            st.execute("DROP SCHEMA public CASCADE");
            st.execute("CREATE SCHEMA public");
            for (String sql : script.replaceAll("(?m)^--.*$", "").split(";")) {
                if (!sql.isBlank()) {
                    st.execute(sql);
                }
            }
            st.execute("CREATE TABLE logo (fund_id VARCHAR(10), bild BYTEA)");
            st.execute("INSERT INTO logo VALUES ('F001', '\\x89504e47'::bytea)");
            st.execute("CREATE SEQUENCE nummer");
        }
    }

    @Test
    void readsPostgresTypes() throws Exception {
        try (var c = connector()) {
            var r = c.query("SELECT f.fund_name, k.value_month, k.as_of, true AS aktiv, l.bild,"
                    + " now()::timestamp AS zeit FROM fund f JOIN fund_kpi k ON k.fund_id = f.fund_id"
                    + " JOIN logo l ON l.fund_id = f.fund_id WHERE f.fund_id = :id ORDER BY k.sort_order",
                    Map.of("id", "F001"));
            List<Object> first = r.rows().getFirst();
            assertThat(first.get(0)).isEqualTo("Global Equity Fonds");
            assertThat(first.get(1)).isEqualTo(new BigDecimal("0.012300"));
            assertThat(first.get(2)).isEqualTo(LocalDate.of(2026, 10, 31));
            assertThat(first.get(3)).isEqualTo(true);
            assertThat(first.get(4)).isEqualTo(new byte[] {(byte) 0x89, 'P', 'N', 'G'});
            assertThat(first.get(5)).isInstanceOf(java.time.LocalDateTime.class);
        }
    }

    @Test
    void failedQueryDoesNotBreakFollowingQueriesOnSameConnection() throws Exception {
        try (var c = connector()) {
            assertThatThrownBy(() -> c.query("SELECT gibt_es_nicht FROM fund", Map.of()))
                    .isInstanceOf(QueryException.class);
            assertThat(c.query("SELECT COUNT(*) FROM fund", Map.of()).rows().getFirst().getFirst()).isEqualTo(2L);
        }
    }

    @Test
    void connectionIsReadOnlyAndWritingCteIsRejected() throws Exception {
        try (var c = connector()) {
            assertThatThrownBy(() -> c.query("SELECT nextval('nummer')", Map.of()))
                    .isInstanceOf(QueryException.class).hasMessageContaining("read-only");
            assertThatThrownBy(() -> c.query("WITH d AS (DELETE FROM fund RETURNING *) SELECT * FROM d", Map.of()))
                    .hasMessage("Nur lesende Abfragen erlaubt: 'DELETE' ist nicht zulässig");
            assertThat(c.query("SELECT COUNT(*) FROM fund", Map.of()).rows().getFirst().getFirst()).isEqualTo(2L);
        }
    }

    @Test
    void cancelAndTimeoutStopLongQueries() throws Exception {
        try (var c = connector()) {
            assertThatThrownBy(() -> c.query("SELECT pg_sleep(30)", Map.of()))
                    .as("Zeitlimit 5 s").isInstanceOf(QueryException.class);
        }
        try (var c = connector()) {
            c.testConnection();
            var worker = Executors.newSingleThreadExecutor();
            try {
                var future = worker.submit(() -> c.query("SELECT pg_sleep(30)", Map.of()));
                Thread.sleep(500);
                c.cancel();
                assertThatThrownBy(() -> future.get(10, TimeUnit.SECONDS))
                        .cause().hasMessage(JdbcConnector.cancelledMessage());
            } finally {
                worker.shutdownNow();
            }
        }
    }

    @Test
    void listsTablesOfPublicSchema() throws Exception {
        try (var c = connector()) {
            assertThat(c.tables(100)).extracting(com.pptupdater.core.data.TableInfo::name)
                    .contains("fund", "fund_kpi", "fund_performance", "risk_allocation", "logo");
        }
    }

    @Test
    void exampleRunsEndToEndOnPostgres() throws Exception {
        var example = new ConfigLoader().loadPresentation(EXAMPLES.resolve("monatsreport.json"));
        var sources = new DataSourcesConfig(List.of(config("fondsdaten"), config("risiko"),
                config("renditen"), config("ziele")))
                .withLibrary(com.pptupdater.core.testsupport.ExampleLibrary.of());
        var updater = new PptUpdater(c -> new DataSources(c, d -> new JdbcConnector(d, System::getenv)),
                java.time.Clock.systemDefaultZone());

        var r = updater.run(new RunRequest(example, sources, Map.of("stichtag", "31.10.2026", "fundId", "F001"), out));

        assertThat(r.report().bindings()).extracting(b -> b.status()).doesNotContain(BindingStatus.ERROR);
        assertThat(r.report().checks()).extracting(k -> k.status()).containsOnly(BindingStatus.OK);
        assertThat(r.output()).isNotEmptyFile();
    }
}
