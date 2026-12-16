package com.pptupdater.core;

import static org.assertj.core.api.Assertions.assertThat;

import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.config.ConfigLoader;
import com.pptupdater.core.config.ConfigValidator;
import com.pptupdater.core.config.DataSourceConfig;
import com.pptupdater.core.config.DataSourcesConfig;
import com.pptupdater.core.config.LoadedPresentation;
import com.pptupdater.core.data.DataSourceConnector;
import com.pptupdater.core.data.DataSources;
import com.pptupdater.core.data.JdbcConnector;
import com.pptupdater.core.data.QueryException;
import com.pptupdater.core.data.QueryResult;
import com.pptupdater.core.library.LibrariesConfig;
import com.pptupdater.core.library.LibraryConfig;
import com.pptupdater.core.library.QueryArguments;
import com.pptupdater.core.library.QueryLibrary;
import com.pptupdater.core.testsupport.ExampleLibrary;
import com.pptupdater.core.run.BindingResult;
import com.pptupdater.core.run.RunException;
import com.pptupdater.core.run.RunRequest;
import com.pptupdater.core.run.RunResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Bindings mit Abfragen aus der Abfrage-Bibliothek. Die Beispiel-Präsentation nutzt schon {@code examples/bibliothek};
 * eine zweite Bibliothek {@code test} (vor der Beispiel-Bibliothek) enthält Abfragen mit eigenen Parameternamen.
 */
class LibraryRunTest {

    private static final Path EXAMPLES = Path.of("..", "examples");
    private static final Map<String, String> PARAMS = Map.of("asOfDate", "31.10.2026", "fundId", "F001");

    @TempDir
    Path dir;

    private String url;
    private LoadedPresentation example;
    private final List<String> executed = Collections.synchronizedList(new ArrayList<>());

    @BeforeEach
    void setUp() throws Exception {
        url = "jdbc:h2:file:" + dir.resolve("fund").toAbsolutePath().toString().replace('\\', '/');
        try (var con = DriverManager.getConnection(url, "sa", ""); var st = con.createStatement()) {
            st.execute("RUNSCRIPT FROM '" + EXAMPLES.resolve("sample-database.sql").toAbsolutePath().toString()
                    .replace('\\', '/') + "'");
        }
        example = new ConfigLoader().loadPresentation(EXAMPLES.resolve("monthly-report.json"));
        Path library = Files.createDirectories(dir.resolve("test-bibliothek"));
        // eigene Parameternamen (fund) wie in einer zentral gepflegten Bibliothek
        Files.writeString(library.resolve("stammdaten.sql"), """
                -- @title.de  Stammdaten eines Fonds
                -- @title.en  Master data of a fund
                -- @source    funddata
                -- @param fund string Fonds-ID | Fund ID
                SELECT fund_name, currency FROM fund WHERE fund_id = :fund
                """);
        Files.writeString(library.resolve("aufteilung.sql"), """
                -- @title.de  Aufteilung der Anleihen
                -- @title.en  Bond breakdown
                -- @param fundId    string
                -- @param asOfDate  date
                -- @param dimension string = rating  rating, laufzeit, waehrung
                SELECT bucket, share FROM fund_bond_breakdown
                 WHERE fund_id = :fundId AND as_of = :asOfDate AND dimension = :dimension ORDER BY sort_order
                """);
    }

    private DataSourcesConfig dataSources() {
        return new DataSourcesConfig(List.of(
                new DataSourceConfig("funddata", null, url, "sa", null, null, null, 1),
                new DataSourceConfig("risk", null, url, "sa", null, null, null, 1),
                new DataSourceConfig("returns", null, url, "sa", null, null, null, 1),
                new DataSourceConfig("targets", null, url, "sa", null, null, null, 1)))
                .withLibrary(QueryLibrary.of(new LibrariesConfig(List.of(
                        new LibraryConfig("test", dir.resolve("test-bibliothek").toString(), false, null),
                        new LibraryConfig("library", EXAMPLES.toAbsolutePath().resolve("library").toString(),
                                true, null))), dir));
    }

    private DataSourceConnector counting(DataSourceConfig ds) {
        JdbcConnector real = new JdbcConnector(ds, name -> null);
        return new DataSourceConnector() {
            @Override
            public QueryResult query(String query, Map<String, Object> parameters) throws QueryException {
                executed.add(query);
                return real.query(query, parameters);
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

    private RunResult run(LoadedPresentation presentation, Path out) throws Exception {
        executed.clear();
        var updater = new PptUpdater(c -> new DataSources(c, this::counting),
                Clock.fixed(Instant.parse("2026-11-18T08:00:00Z"), ZoneId.of("Europe/Vienna")));
        return updater.run(new RunRequest(presentation, dataSources(), PARAMS, out));
    }

    private LoadedPresentation withLibrary() {
        List<BindingConfig> bindings = example.config().bindings().stream().map(b -> switch (b.shape()) {
            case "txt_fund_name", "txt_footer" -> b.withSource(null)
                    .withQuery(null, null, "stammdaten", Map.of("fund", ":fundId"));
            case "chart_bond_rating" -> b.withSource("funddata")
                    .withQuery(null, null, "test:aufteilung", Map.of());
            case "chart_bond_maturity" -> b.withSource("funddata").withQuery(null, null, "aufteilung",
                    Map.of("dimension", "maturity"));
            default -> b;
        }).toList();
        return new LoadedPresentation(example.config().withBindings(bindings), example.configFile());
    }

    /** Ohne Prüfsumme der Daten. */
    private static List<String> summary(RunResult r) {
        return r.report().bindings().stream()
                .map((BindingResult b) -> b.shape() + " " + b.status() + " " + b.source() + " " + b.rows() + " "
                        + b.messages()).toList();
    }

    @Test
    void libraryQueriesGiveTheSameResult() throws Exception {
        RunResult example = run(this.example, dir.resolve("beispiel"));
        int exampleQueries = executed.size();
        RunResult library = run(withLibrary(), dir.resolve("test-lauf"));

        assertThat(summary(library)).isEqualTo(summary(example));
        BindingResult name = result(library, "txt_fund_name");
        assertThat(name.libraryQuery()).isEqualTo("test:stammdaten");
        assertThat(name.querySha256()).hasSize(64);
        assertThat(name.source()).isEqualTo("funddata");
        assertThat(result(example, "txt_fund_name").libraryQuery()).isEqualTo("library:funds/master-data");
        assertThat(result(example, "chart_currencies").libraryQuery()).isNull();
        // txt_fund_name und txt_footer nutzen dieselbe Bibliotheks-Abfrage: sie läuft nur einmal, auch auf den
        // vervielfältigten Folien (Bibliotheks-Abfragen bekommen nur ihre eigenen Parameter)
        assertThat(executed).filteredOn(q -> q.contains("FROM fund WHERE")).hasSize(1);
        assertThat(executed).hasSize(exampleQueries);
        // das Protokoll enthält die Referenz
        assertThat(Files.readString(library.reportFile())).contains("\"libraryQuery\" : \"test:stammdaten\"");
    }

    private static BindingResult result(RunResult r, String shape) {
        return r.report().bindings().stream().filter(b -> b.shape().equals(shape)).findFirst().orElseThrow();
    }

    @Test
    void everyExampleLibraryQueryRunsOnTheExampleDatabaseAndMatchesItsColumns() throws Exception {
        var library = ExampleLibrary.of();
        assertThat(library.problems()).isEmpty();
        assertThat(library.all()).hasSizeGreaterThanOrEqualTo(20);
        var date = java.time.LocalDate.of(2026, 10, 31);
        Map<String, Object> base = Map.of("fundId", "F001", "fund", "F001", "asOfDate", date, "until", date,
                "share_class", "A");
        var connector = new JdbcConnector(new DataSourceConfig("funddata", null, url, "sa", null, null, null, 1),
                name -> null);
        try (connector) {
            for (var q : library.all()) {
                var result = connector.query(q.sql(), QueryArguments.resolve(q, Map.of(), base, date));
                assertThat(result.rowCount()).as(q.ref()).isPositive();
                assertThat(result.columns()).as(q.ref() + ": Spalten wie @column")
                        .map(String::toLowerCase)
                        .containsExactlyElementsOf(q.columns().stream().map(c -> c.name().toLowerCase()).toList());
            }
        }
        var top = library.find("holdings/top-positions").query();
        assertThat(runQuery(top, Map.of("count", "3"), base, date).rowCount()).isEqualTo(3);
    }

    private QueryResult runQuery(com.pptupdater.core.library.LibraryQuery q, Map<String, String> arguments,
                                  Map<String, Object> base, java.time.LocalDate date) throws QueryException {
        try (var c = new JdbcConnector(new DataSourceConfig("funddata", null, url, "sa", null, null, null, 1),
                name -> null)) {
            return c.query(q.sql(), QueryArguments.resolve(q, arguments, base, date));
        }
    }

    @Test
    void validatorReportsLibraryProblems() {
        List<BindingConfig> bindings = example.config().bindings().stream().map(b -> switch (b.shape()) {
            case "txt_fund_name" -> b.withSource(null).withQuery(null, null, "fund/fehlt", Map.of());
            case "txt_footer" -> b.withSource(null).withQuery(null, null, "stammdaten", Map.of());
            case "chart_bond_rating" -> b.withSource(null).withQuery(null, null, "aufteilung",
                    Map.of("dimension", ":gibtsnicht"));
            case "chart_bond_maturity" -> b.withSource("funddata").withQuery("SELECT 1", null, "aufteilung",
                    Map.of());
            case "chart_sectors" -> b.withQuery(b.query(), null, null, Map.of("x", "1"));
            default -> b;
        }).toList();
        // die Beispiel-Präsentation vervielfältigt Folien: fehlende Parameter prüft dann erst der Lauf
        var presentation = example.config().withBindings(bindings);
        assertThat(new ConfigValidator().validate(presentation, dataSources())).containsExactly(
                "Binding 'txt_fund_name': Abfrage 'fund/fehlt' nicht in der Bibliothek gefunden",
                "Binding 'chart_sectors': 'arguments' gilt nur mit 'libraryQuery'",
                "Binding 'chart_bond_rating': 'source' fehlt (die Bibliotheks-Abfrage 'aufteilung' hat kein"
                        + " '@source')",
                "Binding 'chart_bond_maturity': 'libraryQuery' schließt 'query' und 'queryFile' aus");
    }

    @Test
    void hintsAboutColumnsMissingInLibraryDescription() throws Exception {
        var exampleSources = new ConfigLoader().loadDataSources(EXAMPLES.resolve("datasources.json"));
        var validator = new ConfigValidator();
        assertThat(validator.hints(example.config(), exampleSources)).isEmpty();

        List<BindingConfig> bindings = example.config().bindings().stream().map(b -> switch (b.shape()) {
            case "tbl_positions" -> new BindingConfig(b.shape(), b.type(), b.source(), null, null,
                    List.of("security_name", "gewicht:0.0 %"), null, false)
                    .withQuery(null, null, b.libraryQuery(), b.arguments());
            case "chart_since_inception" -> new BindingConfig(b.shape(), b.type(), b.source(), null,
                    new com.pptupdater.core.config.ChartMapping("NAV_DATE:MMM yy", List.of("nav", "Benchmark2"), null, null),
                    null, null, false).withQuery(null, null, b.libraryQuery(), b.arguments());
            default -> b;
        }).toList();
        assertThat(validator.hints(example.config().withBindings(bindings), exampleSources)).hasSize(3)
                .anySatisfy(h -> assertThat(h).startsWith("Binding 'tbl_positions': Spalte 'security_name' ist in "
                        + "der Bibliotheks-Abfrage 'library:funds/positions' nicht beschrieben (@column: "))
                .anySatisfy(h -> assertThat(h).contains("'gewicht'"))
                .anySatisfy(h -> assertThat(h).startsWith("Binding 'chart_since_inception': Spalte 'Benchmark2'"));
    }

    @Test
    void runStopsBeforeWritingWhenLibraryQueryIsMissing() {
        List<BindingConfig> bindings = example.config().bindings().stream().map(b -> b.shape().equals("txt_fund_name")
                ? b.withQuery(null, null, "fund/fehlt", Map.of()) : b).toList();
        var presentation = new LoadedPresentation(example.config().withBindings(bindings), example.configFile());
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> run(presentation, dir.resolve("x")))
                .isInstanceOf(RunException.class)
                .hasMessageContaining("Abfrage 'fund/fehlt' nicht in der Bibliothek gefunden");
        assertThat(dir.resolve("x")).doesNotExist();
    }
}
