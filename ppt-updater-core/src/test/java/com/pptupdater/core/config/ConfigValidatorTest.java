package com.pptupdater.core.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ConfigValidatorTest {

    private final ConfigValidator validator = new ConfigValidator();

    private final DataSourcesConfig dataSources = new DataSourcesConfig(List.of(
            new DataSourceConfig("db", null, "jdbc:h2:mem:x", "sa", null, null)));

    private static final Map<String, ParameterType> PARAMS = params();

    private static Map<String, ParameterType> params() {
        var m = new LinkedHashMap<String, ParameterType>();
        m.put("asOfDate", ParameterType.DATE);
        m.put("fundId", ParameterType.STRING);
        return m;
    }

    private static PresentationConfig presentation(BindingConfig... bindings) {
        return new PresentationConfig("P", "t.pptx", "out_{asOfDate}.pptx", PARAMS, List.of(bindings));
    }

    private static BindingConfig text(String shape, String source, String query) {
        return new BindingConfig(shape, BindingType.TEXT, source, query, null, null, null, false);
    }

    private static BindingConfig chart(String shape, ChartMapping mapping) {
        return new BindingConfig(shape, BindingType.CHART, "db", "SELECT a, b FROM t", mapping, null, null, false);
    }

    @Test
    void validPresentationHasNoProblems() {
        var p = presentation(
                text("txt_a", null, null),
                text("txt_b", "db", "SELECT x FROM t WHERE id = :fundId"),
                new BindingConfig("tbl", BindingType.TABLE, "db", "SELECT * FROM t WHERE d = :asOfDate",
                        null, List.of("a"), 2, false),
                chart("chart", new ChartMapping("a", List.of("b"))));
        assertThat(validator.validate(p, dataSources)).isEmpty();
    }

    @Test
    void reportsAllProblemsAtOnce() {
        var p = new PresentationConfig("", null, "out_{unbekannt}.txt", PARAMS, List.of(
                text("dup", null, null),
                text("dup", null, null),
                new BindingConfig("tbl", BindingType.TABLE, null, null, null, null, null, false)));

        assertThat(validator.validate(p, dataSources)).containsExactly(
                "'name' fehlt",
                "'template' fehlt",
                "'output' muss auf .pptx enden",
                "'output': Platzhalter {unbekannt} ist kein definierter Parameter",
                "Binding 'dup': Shape ist mehrfach gebunden",
                "Binding 'tbl': 'source' fehlt",
                "Binding 'tbl': 'query' fehlt");
    }

    @Test
    void reportsUnknownSourceAndUndefinedQueryParameter() {
        var p = presentation(text("txt", "fehlt", "SELECT a FROM t WHERE x = :fondsId AND d = :asOfDate"));
        assertThat(validator.validate(p, dataSources)).containsExactly(
                "Binding 'txt': Datenquelle 'fehlt' ist nicht definiert",
                "Binding 'txt': Abfrage verwendet :fondsId, das ist kein definierter Parameter");
    }

    @Test
    void textNeedsSourceAndQueryTogether() {
        var p = presentation(text("txt", "db", null));
        assertThat(validator.validate(p, dataSources)).containsExactly(
                "Binding 'txt': 'source' und 'query' nur gemeinsam angeben"
                        + " (oder beide weglassen für reine Parameter-Texte)");
    }

    @Test
    void chartNeedsCompleteMapping() {
        assertThat(validator.validate(presentation(chart("c", null)), dataSources))
                .containsExactly("Binding 'c': 'mapping' fehlt (category und series)");
        assertThat(validator.validate(presentation(chart("c", new ChartMapping(" ", List.of()))), dataSources))
                .containsExactly("Binding 'c': 'mapping.category' fehlt",
                        "Binding 'c': 'mapping.series' braucht mindestens eine Spalte");
    }

    private static BindingConfig chartWithAxis(AxisConfig axis) {
        return new BindingConfig("c", BindingType.CHART, "db", "SELECT a, b FROM t", new ChartMapping("a",
                List.of("b")), null, null, false, null, null, null, null, null, null, null, null, null, null, null,
                false, null, null, axis, null, null);
    }

    @Test
    void axisScaleOptions() {
        assertThat(validator.validate(presentation(chartWithAxis(new AxisConfig(AxisScale.DATA, 0.0, null, null,
                "0", 0.05, AxisPadding.VALUE, true))), dataSources)).isEmpty();
        assertThat(validator.validate(presentation(chartWithAxis(new AxisConfig(AxisScale.DATA, null, null, null,
                null, -0.1, null, false))), dataSources))
                .containsExactly("Binding 'c': 'axis': 'padding' darf nicht negativ sein");
        assertThat(validator.validate(presentation(chartWithAxis(new AxisConfig(AxisScale.FIXED, null, null, null,
                null, 0.1, null, false))), dataSources)).containsExactly(
                "Binding 'c': 'axis': 'padding', 'paddingOf' und 'includeZero' gelten nur für \"scale\": \"data\"",
                "Binding 'c': 'axis': \"scale\": \"fixed\" braucht 'min', 'max' oder 'majorUnit'");
        assertThat(validator.validate(presentation(chartWithAxis(new AxisConfig(AxisScale.AUTO, 0.0, null, null,
                null, null, null, false))), dataSources)).containsExactly(
                "Binding 'c': 'axis': 'min', 'max' und 'majorUnit' gelten nicht für \"scale\": \"auto\"");
    }

    @Test
    void tableOnlyOptionsAreRejectedElsewhere() {
        var b = new BindingConfig("txt", BindingType.TEXT, null, null,
                new ChartMapping("a", List.of("b")), List.of("a"), 1, false);
        assertThat(validator.validate(presentation(b), dataSources)).containsExactly(
                "Binding 'txt': 'mapping' gilt nur für Charts",
                "Binding 'txt': 'columns' gilt nur für Tabellen",
                "Binding 'txt': 'headerRows' gilt nur für Tabellen");
    }

    @Test
    void validatesDefaults() {
        var config = new PresentationConfig("P", "t.pptx", "out_{asOfDate}.pptx", PARAMS, List.of(), null, null,
                null, null, null, false, null, null,
                Map.of("asOfDate", "monatsende(-1)", "fundId", "F001", "fund", "x"));
        assertThat(validator.validate(config, dataSources)).containsExactly(
                "'defaults': Parameter 'fund' ist nicht definiert");
        var bad = new PresentationConfig("P", "t.pptx", "out_{asOfDate}.pptx", PARAMS, List.of(), null, null,
                null, null, null, false, null, null, Map.of("asOfDate", "Ultimo"));
        assertThat(validator.validate(bad, dataSources)).singleElement().asString()
                .startsWith("'defaults': Parameter 'asOfDate': 'Ultimo' ist kein gültiges Datum");
    }

    @Test
    void outputPlaceholderMayHaveFormat() {
        var config = new PresentationConfig("P", "t.pptx", "Bericht_{asOfDate:yyyyMM}_{x:000}.pptx", PARAMS, List.of());
        assertThat(validator.validate(config, dataSources)).noneMatch(p -> p.contains("{asOfDate:yyyyMM}"))
                .anyMatch(p -> p.contains("Platzhalter {x:000} ist kein definierter Parameter"));
    }

    @Test
    void rowsPerSlideOnlyForTablesAndPositive() {
        var onText = new BindingConfig("txt", BindingType.TEXT, null, null, null, null, null, false, null, null, null,
                null, null, null, null, null, null, null, null, false, null, null, null, null, null, 10);
        var zero = new BindingConfig("tbl", BindingType.TABLE, "funddata", "SELECT a FROM t", null, null, null,
                false, null, null, null, null, null, null, null, null, null, null, null, false, null, null, null, null,
                null, 0);
        assertThat(validator.validate(presentation(onText), dataSources))
                .contains("Binding 'txt': 'rowsPerSlide' gilt nur für Tabellen");
        assertThat(validator.validate(presentation(zero), dataSources))
                .contains("Binding 'tbl': 'rowsPerSlide' muss mindestens 1 sein");
    }

    @Test
    void reportsMissingBindingType() {
        var b = new BindingConfig("x", null, null, null, null, null, null, false);
        assertThat(validator.validate(presentation(b), dataSources))
                .containsExactly("Binding 'x': 'type' fehlt (text, table oder chart)");
    }

    @Test
    void validatesDataSources() {
        var ds = new DataSourcesConfig(List.of(
                new DataSourceConfig("a", null, "postgres://x", null, "MY-PASSWORD", 0),
                new DataSourceConfig("a", null, null, null, null, null),
                new DataSourceConfig(null, null, "jdbc:h2:mem:x", null, "OK_NAME", null)));
        assertThat(validator.validate(ds)).containsExactly(
                "Datenquelle 'a': 'jdbcUrl' muss mit 'jdbc:' beginnen",
                "Datenquelle 'a': 'passwordEnv' ist kein gültiger Name einer Umgebungsvariable",
                "Datenquelle 'a': 'queryTimeoutSeconds' muss größer als 0 sein",
                "Datenquelle 'a': ID ist doppelt vergeben",
                "Datenquelle 'a': 'jdbcUrl' fehlt",
                "Datenquelle #3: 'id' fehlt");
    }

    @Test
    void validatesInlineSources() {
        var ok = DataSourceConfig.inline("targets", null, Map.of("targets", new InlineTable(List.of("a", "b"),
                List.of(List.of(1, "x")))));
        var bad = new DataSourceConfig("b", null, "jdbc:h2:mem:x", null, null, null, null, null, SourceType.INLINE,
                Map.of("t", new InlineTable(List.of("a", "b"), List.of(List.of(1), List.of(1, Map.of("x", 1)))),
                        "u", new InlineTable(List.of(), List.of())), null, null);
        var empty = DataSourceConfig.inline("c", null, Map.of());
        var jdbcWithTables = new DataSourceConfig("d", null, "jdbc:h2:mem:x", null, null, null, null, null, null,
                Map.of("t", new InlineTable(List.of("a"), List.of())), null, null);
        assertThat(validator.validate(new DataSourcesConfig(List.of(ok)))).isEmpty();
        assertThat(validator.validate(new DataSourcesConfig(List.of(bad, empty, jdbcWithTables)))).containsExactlyInAnyOrder(
                "Datenquelle 'b': 'jdbcUrl' gilt nur für den Typ 'jdbc'",
                "Datenquelle 'b', Tabelle 't': Zeile 1 hat 1 Werte, erwartet 2",
                "Datenquelle 'b', Tabelle 't': Zeile 2: Werte müssen Zahl, Text, true/false oder null sein",
                "Datenquelle 'b', Tabelle 'u': 'columns' fehlt",
                "Datenquelle 'c': 'tables' fehlt (mindestens eine Tabelle mit festen Werten)",
                "Datenquelle 'd': 'tables' gilt nur für den Typ 'inline'");
    }

    @Test
    void validatesFileSources() {
        var ok = new DataSourcesConfig(List.of(
                DataSourceConfig.file("a", null, SourceType.EXCEL, FileSource.of("daten/planung.xlsx")),
                DataSourceConfig.file("b", null, SourceType.CSV, new FileSource("x.csv", "\\t", "windows-1252", true, "t"))));
        assertThat(validator.validate(ok)).isEmpty();
        var bad = new DataSourcesConfig(List.of(
                DataSourceConfig.file("a", null, SourceType.EXCEL, new FileSource("x.csv", ";", null, null, null)),
                DataSourceConfig.file("b", null, SourceType.CSV, new FileSource("https://x/y.csv", ";;", "gibt-es-nicht",
                        null, null)),
                DataSourceConfig.file("c", null, SourceType.CSV, null),
                new DataSourceConfig("d", null, "jdbc:h2:mem:x", null, null, null, null, null, null, null,
                        FileSource.of("x.csv"), null)));
        assertThat(validator.validate(bad)).containsExactly(
                "Datenquelle 'a': Excel-Datei muss auf .xlsx, .xlsm oder .xls enden",
                "Datenquelle 'a': 'file.delimiter' gilt nur für den Typ 'csv'",
                "Datenquelle 'b': 'file.path' muss ein Dateipfad sein, keine Adresse",
                "Datenquelle 'b': 'file.delimiter' muss genau ein Zeichen sein (oder \\t für Tabulator)",
                "Datenquelle 'b': Unbekannter Zeichensatz: gibt-es-nicht",
                "Datenquelle 'c': 'file.path' fehlt",
                "Datenquelle 'd': 'file' gilt nur für den Typ 'excel/csv'");
    }

    @Test
    void validatesRestSources() {
        var ep = Map.of("kpis", new RestSource.RestEndpoint("/kpis/:fundId", "data"));
        var ok = new DataSourcesConfig(List.of(
                DataSourceConfig.rest("a", null, new RestSource("https://api.example/v1", RestSource.Auth.BEARER, null, ep),
                        null, "TOKEN"),
                DataSourceConfig.rest("b", null, new RestSource("http://localhost:8080", RestSource.Auth.HEADER,
                        "X-API-Key", ep), null, null),
                DataSourceConfig.rest("c", null, new RestSource("http://intern/api", null, null, ep), null, null),
                DataSourceConfig.rest("d", null, new RestSource("http://intern/api", null, null, ep, "none"), null, null),
                DataSourceConfig.rest("e", null, new RestSource("http://intern/api", null, null, ep,
                        "http://proxy.firma.local:8080"), null, null),
                DataSourceConfig.rest("f", null, new RestSource("http://intern/api", null, null, ep, "System"), null,
                        null)));
        assertThat(validator.validate(ok)).isEmpty();
        for (String proxy : List.of("proxy.firma.local", "proxy:0", "proxy:99999", "https://proxy:8080", "a b:80")) {
            var wrong = new DataSourcesConfig(List.of(DataSourceConfig.rest("p", null,
                    new RestSource("http://intern/api", null, null, ep, proxy), null, null)));
            assertThat(validator.validate(wrong)).as(proxy).containsExactly("Datenquelle 'p': 'rest.proxy' muss system,"
                    + " none oder Rechner:Port sein, z. B. proxy.firma.local:8080");
        }
        var bad = new DataSourcesConfig(List.of(
                DataSourceConfig.rest("a", null, new RestSource("http://intern/api", RestSource.Auth.BASIC, "X", Map.of()),
                        "u", null),
                DataSourceConfig.rest("b", null, new RestSource("ftp://x/y", null, null, ep), null, null),
                DataSourceConfig.rest("c", null, new RestSource("https://u:p@x/api?apikey=1", RestSource.Auth.HEADER,
                        null, Map.of("x", new RestSource.RestEndpoint("https://andere/x?token=1", null),
                        "X", new RestSource.RestEndpoint("/x", null))), null, null),
                DataSourceConfig.rest("d", null, null, null, null)));
        assertThat(validator.validate(bad)).containsExactlyInAnyOrder(
                "Datenquelle 'a': Anmeldung nur über https (Passwort bzw. Token würde unverschlüsselt gesendet)",
                "Datenquelle 'a': 'rest.authHeader' gilt nur für 'auth': 'header'",
                "Datenquelle 'a': 'rest.endpoints' fehlt (mindestens ein Endpunkt)",
                "Datenquelle 'b': 'rest.baseUrl' muss mit http:// oder https:// beginnen",
                "Datenquelle 'c': Zugangsdaten nicht in die Adresse schreiben, sondern über 'auth' und den Passwortspeicher"
                        + " bzw. 'passwordEnv' angeben",
                "Datenquelle 'c': 'rest.authHeader' fehlt oder ist kein gültiger Name einer Kopfzeile",
                "Datenquelle 'c', Endpunkt 'x': 'path' ist relativ zu 'rest.baseUrl' anzugeben",
                "Datenquelle 'c', Endpunkt 'x': Zugangsdaten nicht in die Adresse schreiben, sondern über 'auth' und den"
                        + " Passwortspeicher bzw. 'passwordEnv' angeben",
                // welcher der beiden Namen als doppelt gilt, hängt von der Reihenfolge in Map.of ab
                validator.validate(bad).stream().filter(p -> p.contains("doppelt vergeben")).findFirst().orElseThrow(),
                "Datenquelle 'd': 'rest.baseUrl' fehlt");
    }

    @Test
    void inlineSourceRoundTripsThroughJson(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
        java.nio.file.Path file = dir.resolve("datasources.json");
        java.nio.file.Files.writeString(file, """
                {"datasources": [{"id": "targets", "type": "inline",
                  "tables": {"targets": {"columns": ["fund", "target"], "rows": [["A", 5.0], ["B", null]]}}}]}
                """);
        DataSourcesConfig loaded = new ConfigLoader().loadDataSources(file);
        DataSourceConfig ds = loaded.datasources().getFirst();
        assertThat(ds.effectiveType()).isEqualTo(SourceType.INLINE);
        assertThat(ds.tables().get("targets").rows().get(1)).containsExactly("B", null);
        assertThat(validator.validate(loaded)).isEmpty();
        String json = new ConfigLoader().mapper().writeValueAsString(loaded);
        assertThat(json.indexOf("\"type\"")).isLessThan(json.indexOf("\"tables\""));
        assertThat(new ConfigLoader().mapper().writeValueAsString(new DataSourceConfig("db", null, "jdbc:h2:mem:x",
                null, null, null))).doesNotContain("type").doesNotContain("tables");
    }

    @Test
    void validatesChecksAndQueryFiles() {
        var p = new PresentationConfig("P", "t.pptx", "out_{asOfDate}.pptx", PARAMS, List.of(
                new BindingConfig("txt", BindingType.TEXT, "db", "SELECT 1", null, null, null, false, null, "a.sql")),
                null, null, List.of(
                        new CheckConfig("Summe", "db", "SELECT 1 WHERE :unbekannt = 1", null, false),
                        new CheckConfig("Summe", "fehlt", null, null, true),
                        new CheckConfig(null, "db", "SELECT 1", "b.sql", false)));
        assertThat(validator.validate(p, dataSources)).containsExactly(
                "Binding 'txt': 'query' oder 'queryFile' angeben, nicht beides",
                "Prüfung 'Summe': Abfrage verwendet :unbekannt, das ist kein definierter Parameter",
                "Prüfung 'Summe': Name ist doppelt vergeben",
                "Prüfung 'Summe': Datenquelle 'fehlt' ist nicht definiert",
                "Prüfung 'Summe': 'query' fehlt",
                "Prüfung #3: 'name' fehlt",
                "Prüfung #3: 'query' oder 'queryFile' angeben, nicht beides");
    }

    @Test
    void missingQueryFileIsReportedAlsoWithRepeatedSlides(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) {
        // Mit „repeat“ prüft erst der Lauf die Parameter; eine fehlende Datei fällt trotzdem schon vorab auf
        var repeat = new BindingConfig("txt", BindingType.SLIDE, "db", "SELECT fund_id FROM t", null, null, null,
                false, null, null, null, null, SlideMode.REPEAT, null);
        var fromFile = new BindingConfig("txt", BindingType.TEXT, "db", null, null, null, null, false, null,
                "fehlt.sql");
        var p = new LoadedPresentation(presentation(repeat, fromFile), dir.resolve("p.json"));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> validator.requireValid(p, dataSources))
                .isInstanceOf(ConfigException.class)
                .hasMessageContaining("Binding 'txt': Abfrage-Datei nicht lesbar");
    }
}
