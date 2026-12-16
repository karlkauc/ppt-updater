package com.pptupdater.core.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConfigLoaderTest {

    /** Beispielkonfiguration im Projektverzeichnis; Tests laufen im Modulverzeichnis. */
    private static final Path EXAMPLES = Path.of("..", "examples");

    private final ConfigLoader loader = new ConfigLoader();
    private final ConfigValidator validator = new ConfigValidator();

    @Test
    void loadsAndValidatesExampleConfiguration() throws Exception {
        DataSourcesConfig ds = loader.loadDataSources(EXAMPLES.resolve("datasources.json"));
        LoadedPresentation p = loader.loadPresentation(EXAMPLES.resolve("monatsreport.json"));

        validator.requireValid(p, ds);

        assertThat(ds.datasources()).extracting(DataSourceConfig::id)
                .containsExactly("fondsdaten", "risiko", "renditen", "ziele");
        assertThat(ds.find("fondsdaten").orElseThrow().effectiveQueryTimeoutSeconds()).isEqualTo(60);
        assertThat(ds.find("risiko").orElseThrow().effectiveQueryTimeoutSeconds()).isEqualTo(120);

        PresentationConfig c = p.config();
        assertThat(c.parameters().keySet()).containsExactly("stichtag", "fundId");
        assertThat(c.parameters()).containsEntry("stichtag", ParameterType.DATE);
        // Folien 1 bis 5, danach die Funktionsschau (Folien 6 bis 14)
        assertThat(c.bindings()).extracting(BindingConfig::type).startsWith(
                BindingType.TEXT, BindingType.TEXT, BindingType.TEXT, BindingType.TABLE,
                BindingType.CHART, BindingType.CHART, BindingType.TEXT, BindingType.SHAPE, BindingType.SHAPE,
                BindingType.TEXT, BindingType.TEXT).contains(BindingType.SLIDE, BindingType.IMAGE);
        assertThat(c.append()).extracting(com.pptupdater.core.config.AppendConfig::file)
                .containsExactly("Disclaimer.pptx");

        BindingConfig chart = c.bindings().get(4);
        assertThat(chart.mapping().category()).isEqualTo("nav_date");
        assertThat(chart.mapping().series()).containsExactly("nav", "benchmark");
        assertThat(c.bindings().get(10).manual()).isTrue();
        assertThat(c.bindings().get(0).manual()).isFalse();
        assertThat(c.bindings().get(0).hasQuery()).isFalse();

        assertThat(p.templatePath()).isEqualTo(
                EXAMPLES.resolve("Monatsreport_Template.pptx").toAbsolutePath().normalize());
    }

    @Test
    void rejectsPasswordInConfiguration() {
        assertThatThrownBy(() -> loader.loadDataSources(resource("with-password.json")))
                .isInstanceOf(ConfigException.class)
                .hasMessageContaining("Passwörter gehören nicht in die Konfiguration")
                .hasMessageContaining("Zeile 3");
    }

    @Test
    void rejectsUnknownField() {
        assertThatThrownBy(() -> loader.loadPresentation(resource("typo.json")))
                .isInstanceOf(ConfigException.class)
                .hasMessageContaining("Unbekanntes Feld 'querry'");
    }

    @Test
    void rejectsUnknownBindingType() {
        assertThatThrownBy(() -> loader.loadPresentation(resource("bad-type.json")))
                .isInstanceOf(ConfigException.class)
                .hasMessageContaining("Ungültiger Wert 'diagram'");
    }

    @Test
    void reportsMissingFile() {
        assertThatThrownBy(() -> loader.loadPresentation(Path.of("gibt-es-nicht.json")))
                .isInstanceOf(ConfigException.class)
                .hasMessageContaining("Datei nicht gefunden");
    }

    @Test
    void reportsBrokenJson(@TempDir Path dir) throws Exception {
        Path file = Files.writeString(dir.resolve("kaputt.json"), "{ \"name\": ");
        assertThatThrownBy(() -> loader.loadPresentation(file))
                .isInstanceOf(ConfigException.class)
                .hasMessageContaining("Ungültiges JSON");
    }

    @Test
    void saveAndLoadRoundTrip(@TempDir Path dir) throws Exception {
        var original = new PresentationConfig("Test", "t.pptx", "o_{d}.pptx",
                Map.of("d", ParameterType.DATE),
                List.of(new BindingConfig("chart_x", BindingType.CHART, "testdb", "SELECT a, b FROM t",
                        new ChartMapping("a", List.of("b")), null, null, false)));
        Path file = dir.resolve("p.json");
        loader.savePresentation(original, file);

        assertThat(loader.loadPresentation(file).config()).isEqualTo(original);
    }

    @Test
    void relativeH2PathIsResolvedAgainstDataSourcesFile(@TempDir Path dir) throws Exception {
        Path workspace = Files.createDirectories(dir.resolve("arbeitsverzeichnis"));
        Path db = workspace.resolve("datenbank/fonds");
        try (var con = java.sql.DriverManager.getConnection("jdbc:h2:file:" + db.toAbsolutePath(), "sa", "");
             var st = con.createStatement()) {
            st.execute("CREATE TABLE fonds (name VARCHAR(20)); INSERT INTO fonds VALUES ('E 77')");
        }
        Path file = Files.writeString(workspace.resolve("datasources.json"), """
                { "datasources": [ { "id": "fonds", "user": "sa",
                    "jdbcUrl": "jdbc:h2:file:./datenbank/fonds;ACCESS_MODE_DATA=r;IFEXISTS=TRUE" } ] }
                """);
        DataSourcesConfig ds = loader.loadDataSources(file);
        assertThat(ds.find("fonds").orElseThrow().jdbcUrl()).as("gespeicherte URL bleibt relativ")
                .startsWith("jdbc:h2:file:./datenbank/fonds");
        try (var sources = new com.pptupdater.core.data.DataSources(ds)) {
            assertThat(sources.query("fonds", "SELECT name FROM fonds", Map.of()).rows())
                    .containsExactly(List.of("E 77"));
        }
    }

    private static Path resource(String name) throws URISyntaxException {
        return Path.of(ConfigLoaderTest.class.getResource("/config/" + name).toURI());
    }
}
