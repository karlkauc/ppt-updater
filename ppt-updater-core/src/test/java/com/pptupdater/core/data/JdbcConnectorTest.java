package com.pptupdater.core.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pptupdater.core.config.DataSourceConfig;
import com.pptupdater.core.config.DataSourcesConfig;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class JdbcConnectorTest {

    private static final String PASSWORD = "geheim";

    private String url;
    private Connection setup;
    private JdbcConnector connector;

    @BeforeEach
    void createDatabase() throws Exception {
        url = "jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1";
        // Die erste Verbindung legt die Datenbank mit Benutzer sa und Passwort an
        setup = DriverManager.getConnection(url, "sa", PASSWORD);
        try (var st = setup.createStatement()) {
            st.execute("""
                    CREATE TABLE fund_performance (
                        fund_id   CHAR(5),
                        nav_date  DATE,
                        nav       DECIMAL(12, 4),
                        benchmark DECIMAL(12, 4),
                        comment   CLOB,
                        loaded_at TIMESTAMP)""");
            st.execute("""
                    INSERT INTO fund_performance VALUES
                      ('F001', DATE '2026-08-31', 101.5,  100.0, 'Start', TIMESTAMP '2026-09-01 06:00:00'),
                      ('F001', DATE '2026-09-30', 103.25, 101.0, NULL,    TIMESTAMP '2026-10-01 06:00:00'),
                      ('F001', DATE '2026-10-31', 102.0,  NULL,  NULL,    NULL),
                      ('F002', DATE '2026-10-31', 55.0,   54.0,  NULL,    NULL)""");
        }
        connector = new JdbcConnector(config(url, "PPT_TEST_PASSWORD"), Map.of("PPT_TEST_PASSWORD", PASSWORD)::get);
    }

    @AfterEach
    void closeDatabase() throws Exception {
        connector.close();
        setup.close();
    }

    private static DataSourceConfig config(String url, String passwordEnv) {
        return new DataSourceConfig("testdb", null, url, "sa", passwordEnv, 5);
    }

    @Test
    void readsRowsWithNormalizedTypes() throws Exception {
        QueryResult r = connector.query("""
                SELECT fund_id, nav_date AS "Datum", nav, benchmark, comment, loaded_at
                FROM fund_performance WHERE fund_id = :fundId ORDER BY nav_date""",
                Map.of("fundId", "F001"));

        assertThat(r.columns()).containsExactly("FUND_ID", "Datum", "NAV", "BENCHMARK", "COMMENT", "LOADED_AT");
        assertThat(r.rowCount()).isEqualTo(3);
        assertThat(r.rows().getFirst()).containsExactly("F001", LocalDate.of(2026, 8, 31),
                new BigDecimal("101.5000"), new BigDecimal("100.0000"), "Start",
                LocalDateTime.of(2026, 9, 1, 6, 0));
        assertThat(r.rows().get(2)).containsExactly("F001", LocalDate.of(2026, 10, 31),
                new BigDecimal("102.0000"), null, null, null);
    }

    @Test
    void bindsDateAndRepeatedParameters() throws Exception {
        QueryResult r = connector.query("""
                SELECT nav_date FROM fund_performance
                WHERE fund_id = :fundId AND nav_date <= :stichtag AND fund_id <> 'x' || :fundId
                ORDER BY nav_date""",
                Map.of("fundId", "F001", "stichtag", LocalDate.of(2026, 9, 30)));

        assertThat(r.rows()).extracting(row -> row.getFirst())
                .containsExactly(LocalDate.of(2026, 8, 31), LocalDate.of(2026, 9, 30));
    }

    @Test
    void parameterValuesAreNotInterpretedAsSql() throws Exception {
        QueryResult r = connector.query("SELECT nav FROM fund_performance WHERE fund_id = :fundId",
                Map.of("fundId", "F001' OR '1'='1"));
        assertThat(r.isEmpty()).isTrue();
    }

    @Test
    void columnLookupIgnoresCase() throws Exception {
        QueryResult r = connector.query("SELECT nav_date, nav FROM fund_performance WHERE fund_id = 'F002'",
                Map.of());
        assertThat(r.value(0, "nav")).isEqualTo(new BigDecimal("55.0000"));
        assertThatThrownBy(() -> r.value(0, "benchmark"))
                .hasMessage("Spalte 'benchmark' fehlt im Abfrageergebnis; vorhanden: [NAV_DATE, NAV]");
    }

    @Test
    void acceptsWithAndLeadingComments() throws Exception {
        assertThat(connector.query("""
                -- Kennzahlen
                /* mehrzeilig
                   */ WITH x AS (SELECT 1 AS a) SELECT a FROM x""", Map.of()).rowCount()).isEqualTo(1);
    }

    @Test
    void rejectsWritingStatements() {
        for (String sql : List.of("DELETE FROM fund_performance", "  update fund_performance SET nav = 0",
                "-- SELECT\nDROP TABLE fund_performance", "selection")) {
            assertThatThrownBy(() -> connector.query(sql, Map.of()))
                    .as(sql)
                    .isInstanceOf(QueryException.class)
                    .hasMessage("Nur lesende Abfragen erlaubt (SELECT oder WITH)");
        }
    }

    @Test
    void rejectsSecondStatementAndWritingCte() {
        assertThatThrownBy(() -> connector.query("SELECT 1; DELETE FROM fund_performance", Map.of()))
                .hasMessage("Nur eine Anweisung je Abfrage erlaubt (kein ';' in der Mitte)");
        assertThatThrownBy(() -> connector.query("SELECT * FROM fund_performance FOR UPDATE", Map.of()))
                .hasMessage("Nur lesende Abfragen erlaubt: 'UPDATE' ist nicht zulässig");
    }

    @Test
    void enforcesRowLimitAndPreviewTruncates() throws Exception {
        var limited = new DataSourceConfig("testdb", null, url, "sa", "PPT_TEST_PASSWORD", 5, 2);
        try (var c = new JdbcConnector(limited, Map.of("PPT_TEST_PASSWORD", PASSWORD)::get)) {
            assertThat(c.query("SELECT * FROM fund_performance WHERE fund_id = 'F002'", Map.of()).rowCount())
                    .isEqualTo(1);
            assertThatThrownBy(() -> c.query("SELECT * FROM fund_performance", Map.of()))
                    .isInstanceOf(QueryException.class)
                    .hasMessage("Abfrage liefert mehr als 2 Zeilen (Grenze 'maxRows' der Datenquelle 'testdb')");
        }
        assertThat(connector.preview("SELECT * FROM fund_performance", Map.of(), 3).rowCount()).isEqualTo(3);
    }

    @Test
    void rejectsPasswordInUrlBeforeConnecting() {
        try (var c = new JdbcConnector(config(url + ";PASSWORD=geheim", null), name -> null)) {
            assertThatThrownBy(c::testConnection)
                    .isInstanceOf(QueryException.class)
                    .hasMessage("Datenquelle 'testdb': Passwort nicht in der JDBC-URL angeben, sondern über "
                            + "'passwordEnv' oder den Passwortspeicher");
        }
    }

    @Test
    void cancelStopsRunningQuery() throws Exception {
        connector.testConnection();
        var worker = java.util.concurrent.Executors.newSingleThreadExecutor();
        try {
            var future = worker.submit(() -> connector.query(
                    "SELECT SUM(MOD(X * 7, 13)) FROM SYSTEM_RANGE(1, 10000000000)", Map.of()));
            Thread.sleep(300);
            connector.cancel();
            assertThatThrownBy(() -> future.get(10, java.util.concurrent.TimeUnit.SECONDS))
                    .hasCauseInstanceOf(QueryException.class)
                    .cause().hasMessage(JdbcConnector.cancelledMessage());
            assertThatThrownBy(() -> connector.query("SELECT 1", Map.of())).hasMessage(JdbcConnector.cancelledMessage());
        } finally {
            worker.shutdownNow();
        }
    }

    @Test
    void listsTablesWithColumns() throws Exception {
        try (var st = setup.createStatement()) {
            st.execute("CREATE VIEW v_nav AS SELECT fund_id, nav FROM fund_performance");
        }
        var tables = connector.tables(100);
        assertThat(tables).extracting(TableInfo::name).containsExactly("FUND_PERFORMANCE", "V_NAV");
        assertThat(tables.getFirst().columns()).containsExactly("FUND_ID", "NAV_DATE", "NAV", "BENCHMARK", "COMMENT",
                "LOADED_AT");
        assertThat(connector.tables(1)).hasSize(1);
    }

    @Test
    void readsBinaryColumnsAsBytes() throws Exception {
        QueryResult r = connector.query("SELECT X'89504E47' AS bild, CAST(X'0102' AS BLOB) AS blob_spalte", Map.of());
        assertThat(r.rows().getFirst().get(0)).isEqualTo(new byte[] {(byte) 0x89, 'P', 'N', 'G'});
        assertThat(r.rows().getFirst().get(1)).isEqualTo(new byte[] {1, 2});
    }

    @Test
    void reportsMissingParameterValue() {
        assertThatThrownBy(() -> connector.query("SELECT 1 FROM fund_performance WHERE fund_id = :fundId",
                Map.of()))
                .isInstanceOf(QueryException.class)
                .hasMessage("Kein Wert für Parameter :fundId");
    }

    @Test
    void reportsSqlErrorsAsQueryException() {
        assertThatThrownBy(() -> connector.query("SELECT gibt_es_nicht FROM fund_performance", Map.of()))
                .isInstanceOf(QueryException.class)
                .hasMessageContaining("GIBT_ES_NICHT");
    }

    @Test
    void testsConnectionAndNamesDatabase() throws Exception {
        assertThat(connector.testConnection()).startsWith("H2 ");
    }

    @Test
    void connectionTestReportsWrongPassword() {
        try (var c = new JdbcConnector(config(url, "PW"), name -> "falsch")) {
            assertThatThrownBy(c::testConnection)
                    .isInstanceOf(QueryException.class)
                    .hasMessageStartingWith("Verbindung zu Datenquelle 'testdb' fehlgeschlagen");
        }
    }

    @Test
    void reportsMissingPasswordVariable() {
        try (var c = new JdbcConnector(config(url, "NICHT_GESETZT"), name -> null)) {
            assertThatThrownBy(() -> c.query("SELECT 1", Map.of()))
                    .isInstanceOf(QueryException.class)
                    .hasMessage("Umgebungsvariable NICHT_GESETZT mit dem Passwort für Datenquelle"
                            + " 'testdb' ist nicht gesetzt");
        }
    }

    @Test
    void reportsWrongPassword() {
        try (var c = new JdbcConnector(config(url, "PW"), name -> "falsch")) {
            assertThatThrownBy(() -> c.query("SELECT 1", Map.of()))
                    .isInstanceOf(QueryException.class)
                    .hasMessageStartingWith("Verbindung zu Datenquelle 'testdb' fehlgeschlagen");
        }
    }

    @Test
    void reportsMissingDriver() {
        try (var c = new JdbcConnector(config("jdbc:unbekannt://host/db", null), name -> null)) {
            assertThatThrownBy(() -> c.query("SELECT 1", Map.of()))
                    .isInstanceOf(QueryException.class)
                    .hasMessage("Verbindung zu Datenquelle 'testdb' fehlgeschlagen:"
                            + " Kein JDBC-Treiber für diese URL gefunden");
        }
    }

    @Test
    void dataSourcesReuseConnectorsAndCloseAll() throws Exception {
        List<String> created = new ArrayList<>();
        List<String> closed = new ArrayList<>();
        var config = new DataSourcesConfig(List.of(config(url, "PPT_TEST_PASSWORD")));

        try (var sources = new DataSources(config, ds -> {
            created.add(ds.id());
            var real = new JdbcConnector(ds, Map.of("PPT_TEST_PASSWORD", PASSWORD)::get);
            return new DataSourceConnector() {
                @Override
                public QueryResult query(String q, Map<String, Object> p) throws QueryException {
                    return real.query(q, p);
                }

                @Override
                public void close() {
                    closed.add(ds.id());
                    real.close();
                }
            };
        })) {
            assertThat(sources.query("testdb", "SELECT COUNT(*) FROM fund_performance", Map.of())
                    .rows().getFirst().getFirst()).isEqualTo(4L);
            sources.query("testdb", "SELECT 1", Map.of());
            assertThatThrownBy(() -> sources.get("fehlt"))
                    .hasMessage("Datenquelle 'fehlt' ist nicht definiert");
        }
        assertThat(created).containsExactly("testdb");
        assertThat(closed).containsExactly("testdb");
    }
}
