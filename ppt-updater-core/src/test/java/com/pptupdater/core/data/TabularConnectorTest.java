package com.pptupdater.core.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pptupdater.core.config.DataSourceConfig;
import com.pptupdater.core.config.DataSourcesConfig;
import com.pptupdater.core.config.InlineTable;
import com.pptupdater.core.secret.PasswordResolver;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Feste Werte als Tabellen in H2 im Speicher, abgefragt mit SQL. */
class TabularConnectorTest {

    private static final DataSourceConfig ZIELE = DataSourceConfig.inline("ziele", null, Map.of(
            "Ziele 2025", new InlineTable(List.of("Fonds", "Ziel", "Stichtag", "Value"), List.of(
                    List.of("A", 5, "2025-12-31", 1.5),
                    List.of("B", 4.25, "2025-12-31", 2),
                    Arrays.asList("C", null, null, null)))));

    private static DataSourceConnector connector() {
        return Connectors.create(ZIELE, PasswordResolver.environmentOnly(name -> null));
    }

    @Test
    void queriesInlineValuesWithParameters() throws Exception {
        try (DataSourceConnector c = connector()) {
            assertThat(c).isInstanceOf(TabularConnector.class);
            QueryResult r = c.query("SELECT fonds, ziel, stichtag, value FROM ziele_2025 WHERE fonds = :fonds",
                    Map.of("fonds", "B"));
            assertThat(r.columns()).containsExactly("FONDS", "ZIEL", "STICHTAG", "VALUE");
            assertThat(r.rows()).singleElement().satisfies(row -> {
                assertThat(row.get(0)).isEqualTo("B");
                assertThat((BigDecimal) row.get(1)).isEqualByComparingTo("4.25");
                assertThat(row.get(2)).isEqualTo(LocalDate.of(2025, 12, 31));
                assertThat((BigDecimal) row.get(3)).isEqualByComparingTo("2");
            });
            // zweite Abfrage auf derselben Verbindung, Daten werden nicht erneut geladen
            assertThat(c.query("SELECT COUNT(*) AS n FROM ziele_2025 WHERE ziel IS NULL", Map.of()).rows())
                    .containsExactly(List.of(1L));
        }
    }

    @Test
    void integerColumnsStayIntegers() throws Exception {
        DataSourceConfig ds = DataSourceConfig.inline("x", null, Map.of("t", new InlineTable(List.of("n"),
                List.of(List.of(1), List.of(2L)))));
        try (DataSourceConnector c = Connectors.create(ds, PasswordResolver.environmentOnly(name -> null))) {
            assertThat(c.query("SELECT n FROM t ORDER BY n", Map.of()).rows())
                    .containsExactly(List.of(1L), List.of(2L));
        }
    }

    @Test
    void onlyReadingQueriesAreAllowedAndDataSurvivesErrors() throws Exception {
        try (DataSourceConnector c = connector()) {
            assertThatThrownBy(() -> c.query("DELETE FROM ziele_2025", Map.of()))
                    .isInstanceOf(QueryException.class);
            assertThatThrownBy(() -> c.query("SELECT * FROM gibt_es_nicht", Map.of()))
                    .isInstanceOf(QueryException.class);
            assertThat(c.query("SELECT * FROM ziele_2025", Map.of()).rowCount()).isEqualTo(3);
        }
    }

    @Test
    void describesTablesAndConnection() throws Exception {
        try (DataSourceConnector c = connector()) {
            assertThat(c.testConnection()).isEqualTo("Feste Werte: 1 Tabelle(n)");
            assertThat(c.tables(10)).singleElement().satisfies(t -> {
                assertThat(t.name()).isEqualTo("ZIELE_2025");
                assertThat(t.columns()).containsExactly("FONDS", "ZIEL", "STICHTAG", "VALUE");
            });
        }
    }

    @Test
    void cancelStopsFurtherQueries() {
        DataSourceConnector c = connector();
        c.cancel();
        assertThatThrownBy(() -> c.query("SELECT * FROM ziele_2025", Map.of()))
                .hasMessage("Abfrage abgebrochen");
        c.close();
    }

    @Test
    void dataSourcesUseOneConnectionForInlineValues() throws Exception {
        assertThat(ZIELE.effectiveMaxConnections()).isEqualTo(1);
        try (DataSources sources = new DataSources(new DataSourcesConfig(List.of(ZIELE)))) {
            assertThat(sources.query("ziele", "SELECT fonds FROM ziele_2025 ORDER BY fonds", Map.of()).rowCount())
                    .isEqualTo(3);
        }
    }
}
