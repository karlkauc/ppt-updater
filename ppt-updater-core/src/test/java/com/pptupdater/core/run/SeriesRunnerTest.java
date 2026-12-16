package com.pptupdater.core.run;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pptupdater.core.PptUpdater;
import com.pptupdater.core.config.ConfigLoader;
import com.pptupdater.core.config.ConfigValidator;
import com.pptupdater.core.config.DataSourceConfig;
import com.pptupdater.core.config.DataSourcesConfig;
import com.pptupdater.core.config.LoadedPresentation;
import com.pptupdater.core.config.ParameterType;
import com.pptupdater.core.config.PresentationConfig;
import com.pptupdater.core.config.SeriesConfig;
import com.pptupdater.core.data.DataSources;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Serienlauf (F20) mit Beispielkonfiguration und Beispieldatenbank (Fonds F001 und F002). */
class SeriesRunnerTest {

    private static final Path EXAMPLES = Path.of("..", "examples");

    @TempDir
    Path out;

    private DataSourcesConfig dataSources;
    private LoadedPresentation example;
    private final SeriesRunner runner = new SeriesRunner(new PptUpdater(), DataSources::new);

    @BeforeEach
    void setUp() throws Exception {
        String script = EXAMPLES.resolve("beispiel-datenbank.sql").toAbsolutePath().toString().replace('\\', '/');
        // je Datenquelle eine eigene Datenbank im Speicher, beim Verbinden mit Beispieldaten gefüllt
        String init = ";INIT=RUNSCRIPT FROM '" + script + "'";
        dataSources = new DataSourcesConfig(List.of(
                new DataSourceConfig("fondsdaten", null, "jdbc:h2:mem:f" + UUID.randomUUID() + init, null, null, null),
                new DataSourceConfig("risiko", null, "jdbc:h2:mem:r" + UUID.randomUUID() + init, null, null, null),
                new DataSourceConfig("renditen", null, "jdbc:h2:mem:c" + UUID.randomUUID() + init, null, null, null),
                new DataSourceConfig("ziele", null, "jdbc:h2:mem:z" + UUID.randomUUID() + init, null, null, null)))
                .withLibrary(com.pptupdater.core.testsupport.ExampleLibrary.of());
        example = new ConfigLoader().loadPresentation(EXAMPLES.resolve("monatsreport.json"));
    }

    private LoadedPresentation withSeries(SeriesConfig series) {
        PresentationConfig c = example.config();
        return new LoadedPresentation(new PresentationConfig(c.name(), c.template(), c.output(), c.parameters(),
                c.bindings(), series), example.configFile());
    }

    private RunRequest request(LoadedPresentation p) {
        return new RunRequest(p, dataSources, Map.of("stichtag", "31.10.2026"), out);
    }

    @Test
    void opensEachDataSourceOnceForTheWholeSeries() throws Exception {
        List<String> opened = new ArrayList<>();
        java.util.function.Function<DataSourcesConfig, DataSources> counting = config -> new DataSources(config,
                ds -> {
                    opened.add(ds.id());
                    return new com.pptupdater.core.data.JdbcConnector(ds, name -> null);
                });
        var p = withSeries(new SeriesConfig("fundId", null, "fondsdaten", "SELECT fund_id FROM fund ORDER BY fund_id"));

        var result = new SeriesRunner(new PptUpdater(counting, java.time.Clock.systemDefaultZone()), counting)
                .run(request(p), null, new SeriesListener() {
                });

        assertThat(result.items()).hasSize(2);
        assertThat(opened).containsExactlyInAnyOrder("fondsdaten", "risiko", "renditen", "ziele");
    }

    @Test
    void runsOncePerValueFromQuery() throws Exception {
        var p = withSeries(new SeriesConfig("fundId", null, "fondsdaten", "SELECT fund_id FROM fund ORDER BY fund_id"));
        List<String> events = new ArrayList<>();

        var result = runner.run(request(p), null, new SeriesListener() {
            @Override
            public void valuesResolved(List<String> values) {
                events.add("Werte " + values);
            }

            @Override
            public void valueStarted(int index, int total, String value) {
                events.add("Start " + (index + 1) + "/" + total + " " + value);
            }
        });

        assertThat(events).containsExactly("Werte [F001, F002]", "Start 1/2 F001", "Start 2/2 F002");
        assertThat(result.parameter()).isEqualTo("fundId");
        assertThat(result.items()).extracting(SeriesRunner.Item::value, SeriesRunner.Item::status).containsExactly(
                org.assertj.core.groups.Tuple.tuple("F001", BindingStatus.WARNING),
                org.assertj.core.groups.Tuple.tuple("F002", BindingStatus.OK));
        assertThat(result.status()).isEqualTo(BindingStatus.WARNING);
        assertThat(out.resolve("Monatsreport_F001_2026-10-31.pptx")).exists();
        assertThat(out.resolve("Monatsreport_F002_2026-10-31.pptx")).exists();
        assertThat(result.items().get(1).result().report().parameters()).containsEntry("fundId", "F002");
    }

    @Test
    void usesFixedValuesOrExplicitOverride() throws Exception {
        var p = withSeries(new SeriesConfig("fundId", List.of("F002", " F002 ", ""), null, null));
        assertThat(runner.run(request(p), null, new SeriesListener() { }).items())
                .extracting(SeriesRunner.Item::value).containsExactly("F002");
        assertThat(runner.run(request(p), List.of("F001"), new SeriesListener() { }).items())
                .extracting(SeriesRunner.Item::value).containsExactly("F001");
    }

    @Test
    void failingValueDoesNotStopTheSeries() throws Exception {
        // Serie über den Stichtag: ein ungültiges Datum scheitert, die anderen laufen
        PresentationConfig c = example.config();
        var params = new LinkedHashMap<>(c.parameters());
        var p = new LoadedPresentation(new PresentationConfig(c.name(), c.template(), c.output(), params, c.bindings(),
                new SeriesConfig("stichtag", List.of("31.10.2026", "kein-datum", "30.09.2026"), null, null)),
                example.configFile());

        var result = runner.run(new RunRequest(p, dataSources, Map.of("fundId", "F001"), out), null,
                new SeriesListener() { });

        assertThat(result.items()).extracting(SeriesRunner.Item::status)
                .containsExactly(BindingStatus.WARNING, BindingStatus.ERROR, BindingStatus.WARNING);
        assertThat(result.items().get(1).problems()).singleElement().asString().contains("kein gültiges Datum");
        assertThat(result.count(BindingStatus.ERROR)).isEqualTo(1);
        assertThat(out.resolve("Monatsreport_F001_2026-09-30.pptx")).exists();
    }

    @Test
    void rejectsPresentationWithoutSeries() {
        assertThatThrownBy(() -> runner.run(request(withSeries(null)), null, new SeriesListener() { }))
                .isInstanceOf(RunException.class)
                .hasMessageContaining("kein Serienlauf eingerichtet");
    }

    @Test
    void validatesSeriesConfiguration() {
        var v = new ConfigValidator();
        PresentationConfig c = example.config();
        var noPlaceholder = new PresentationConfig(c.name(), c.template(), "Report_{stichtag}.pptx", c.parameters(),
                c.bindings(), new SeriesConfig("fundId", List.of("A"), "fondsdaten", "SELECT 1 FROM fund WHERE x = :fundId"));
        assertThat(v.validate(noPlaceholder, dataSources)).containsExactly(
                "Serienlauf: 'output' muss {fundId} enthalten, sonst überschreiben sich die Präsentationen der Serie",
                "Serienlauf: entweder 'values' oder 'source' und 'query' angeben",
                "Serienlauf: Abfrage darf den Serienparameter :fundId nicht verwenden");

        var unknown = new PresentationConfig(c.name(), c.template(), c.output(), c.parameters(), c.bindings(),
                new SeriesConfig("fonds", null, "fehlt", "SELECT 1"));
        assertThat(v.validate(unknown, dataSources)).containsExactly(
                "Serienlauf: 'fonds' ist kein definierter Parameter",
                "Serienlauf: 'output' muss {fonds} enthalten, sonst überschreiben sich die Präsentationen der Serie",
                "Serienlauf: Datenquelle 'fehlt' ist nicht definiert");
        assertThat(ParameterType.STRING).isNotNull();
    }

    @Test
    void readsValueQueryFromFile(@TempDir Path dir) throws Exception {
        java.nio.file.Files.createDirectories(dir.resolve("sql"));
        java.nio.file.Files.writeString(dir.resolve("sql/fonds.sql"), "SELECT fund_id FROM fund ORDER BY fund_id DESC");
        PresentationConfig c = example.config();
        var p = new LoadedPresentation(new PresentationConfig(c.name(), c.template(), c.output(), c.parameters(),
                c.bindings(), new SeriesConfig("fundId", null, "fondsdaten", null, "sql/fonds.sql")),
                dir.resolve("report.json"));

        assertThat(runner.resolveValues(request(p))).containsExactly("F002", "F001");

        java.nio.file.Files.writeString(dir.resolve("sql/fonds.sql"), "SELECT fund_id FROM fund WHERE x = :fundId");
        assertThatThrownBy(() -> new ConfigValidator().requireValid(p, dataSources))
                .hasMessageContaining("Abfrage darf den Serienparameter :fundId nicht verwenden");

        var missing = new LoadedPresentation(new PresentationConfig(c.name(), c.template(), c.output(),
                c.parameters(), c.bindings(), new SeriesConfig("fundId", null, "fondsdaten", null, "fehlt.sql")),
                dir.resolve("report.json"));
        assertThatThrownBy(() -> runner.resolveValues(request(missing)))
                .hasMessageContaining("Serienlauf: Abfrage-Datei nicht lesbar");

        var both = new PresentationConfig(c.name(), c.template(), c.output(), c.parameters(), c.bindings(),
                new SeriesConfig("fundId", null, "fondsdaten", "SELECT 1", "sql/fonds.sql"));
        assertThat(new ConfigValidator().validate(both, dataSources))
                .contains("Serienlauf: 'query' oder 'queryFile' angeben, nicht beides");
    }
}
