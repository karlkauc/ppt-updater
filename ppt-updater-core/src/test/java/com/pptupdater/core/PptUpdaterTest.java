package com.pptupdater.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.config.BindingType;
import com.pptupdater.core.config.ConfigLoader;
import com.pptupdater.core.config.DataSourceConfig;
import com.pptupdater.core.config.DataSourcesConfig;
import com.pptupdater.core.config.LoadedPresentation;
import com.pptupdater.core.config.PresentationConfig;
import com.pptupdater.core.data.DataSources;
import com.pptupdater.core.pptx.ChartXml;
import com.pptupdater.core.pptx.ShapeIndex;
import com.pptupdater.core.pptx.TableXml;
import com.pptupdater.core.run.BindingResult;
import com.pptupdater.core.run.BindingStatus;
import com.pptupdater.core.run.RunException;
import com.pptupdater.core.run.RunListener;
import com.pptupdater.core.run.RunRequest;
import com.pptupdater.core.run.RunResult;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFGraphicFrame;
import org.apache.poi.xslf.usermodel.XSLFTable;
import org.apache.poi.xslf.usermodel.XSLFTextShape;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Ende-zu-Ende: Beispielkonfiguration, Beispielvorlage und eine H2-Datenbank mit passenden Tabellen. */
class PptUpdaterTest {

    private static final Path EXAMPLES = Path.of("..", "examples");
    private static final Map<String, String> PARAMS = Map.of("asOfDate", "31.10.2026", "fundId", "F001");

    @TempDir
    Path out;

    private Connection db;
    private DataSourcesConfig dataSources;
    private LoadedPresentation example;
    private final PptUpdater updater = new PptUpdater(DataSources::new,
            Clock.fixed(Instant.parse("2026-11-18T08:00:00Z"), ZoneId.of("Europe/Vienna")));

    @BeforeEach
    void setUp() throws Exception {
        String url = "jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1";
        db = DriverManager.getConnection(url);
        try (var st = db.createStatement()) {
            // Tabellen der Folien 6 bis 14 aus dem Beispielskript; die übrigen mit eigenen Testdaten
            st.execute("RUNSCRIPT FROM '" + EXAMPLES.resolve("sample-database.sql").toAbsolutePath().toString()
                    .replace('\\', '/') + "'");
            st.execute("DROP TABLE fund, fund_kpi, fund_performance, fund_holding, fund_status, risk_allocation");
            st.execute("CREATE TABLE fund (fund_id VARCHAR(10), fund_name VARCHAR(100), currency CHAR(3))");
            st.execute("INSERT INTO fund VALUES ('F001', 'Global Equity Fund', 'EUR'), ('F002', 'Renten', 'CHF')");
            st.execute("""
                    CREATE TABLE fund_kpi (fund_id VARCHAR(10), as_of DATE, label VARCHAR(50),
                      value_month DECIMAL(10, 6), value_ytd DECIMAL(10, 6), sort_order INT)""");
            st.execute("""
                    INSERT INTO fund_kpi VALUES
                      ('F001', DATE '2026-10-31', 'Performance', 0.0123, 0.0642, 1),
                      ('F001', DATE '2026-10-31', 'Volatility', 0.041, 0.0388, 2),
                      ('F001', DATE '2026-10-31', 'Max. Drawdown', -0.021, -0.053, 3),
                      ('F001', DATE '2026-09-30', 'Performance', 0.5, 0.5, 1)""");
            st.execute("CREATE TABLE fund_performance (fund_id VARCHAR(10), nav_date DATE, nav DECIMAL(12, 4),"
                    + " benchmark DECIMAL(12, 4))");
            st.execute("""
                    INSERT INTO fund_performance VALUES
                      ('F001', DATE '2026-08-31', 100.0, 100.0),
                      ('F001', DATE '2026-09-30', 101.5, 100.8),
                      ('F001', DATE '2026-10-31', 102.25, 101.1),
                      ('F001', DATE '2026-11-30', 999, 999)""");
            st.execute("CREATE TABLE fund_holding (fund_id VARCHAR(10), as_of DATE, position VARCHAR(100),"
                    + " weight DECIMAL(5, 4), info_url VARCHAR(200), sort_order INT)");
            st.execute("""
                    INSERT INTO fund_holding VALUES
                      ('F001', DATE '2026-10-31', 'Microsoft', 0.064, 'https://example.com/msft', 1),
                      ('F001', DATE '2026-10-31', 'Nestlé', 0.048, 'https://example.com/nesn', 2)""");
            st.execute("CREATE TABLE fund_status (fund_id VARCHAR(10), as_of DATE, status VARCHAR(10),"
                    + " invested DECIMAL(5, 4))");
            st.execute("INSERT INTO fund_status VALUES ('F001', DATE '2026-10-31', 'green', 0.965)");
            st.execute("CREATE TABLE risk_allocation (fund_id VARCHAR(10), as_of DATE, risk_class VARCHAR(20),"
                    + " share DECIMAL(5, 4))");
            st.execute("""
                    INSERT INTO risk_allocation VALUES
                      ('F001', DATE '2026-10-31', 'Low', 0.5),
                      ('F001', DATE '2026-10-31', 'High', 0.5)""");
        }
        dataSources = new DataSourcesConfig(List.of(
                new DataSourceConfig("funddata", null, url, null, null, null),
                new DataSourceConfig("risk", null, url, null, null, null),
                new DataSourceConfig("returns", null, url, null, null, null),
                new DataSourceConfig("targets", null, url, null, null, null)))
                .withLibrary(com.pptupdater.core.testsupport.ExampleLibrary.of());
        example = new ConfigLoader().loadPresentation(EXAMPLES.resolve("monthly-report.json"));
    }

    @AfterEach
    void tearDown() throws Exception {
        db.close();
    }

    private RunResult run(LoadedPresentation p, Map<String, String> params) throws RunException {
        return updater.run(new RunRequest(p, dataSources, params, out));
    }

    private static BindingResult result(RunResult r, String shape) {
        return r.report().bindings().stream().filter(b -> b.shape().equals(shape)).findFirst().orElseThrow();
    }

    private static String sha256(Path file) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
    }

    private static XMLSlideShow open(Path file) throws Exception {
        try (InputStream in = Files.newInputStream(file)) {
            return new XMLSlideShow(in);
        }
    }

    private static String text(ShapeIndex index, String shape, int occurrence) {
        return ((XSLFTextShape) index.find(shape).get(occurrence).shape()).getText();
    }

    @Test
    void runsExampleEndToEnd() throws Exception {
        String templateHash = sha256(example.templatePath());

        RunResult r = run(example, PARAMS);

        assertThat(r.output()).isEqualTo(out.resolve("MonthlyReport_F001_2026-10-31.pptx"));
        assertThat(r.reportFile()).isEqualTo(out.resolve("MonthlyReport_F001_2026-10-31.report.json"));
        assertThat(sha256(example.templatePath())).as("Vorlage unverändert").isEqualTo(templateHash);
        assertThat(r.report().templateSha256()).isEqualTo(templateHash);
        assertThat(com.pptupdater.core.testsupport.OoxmlSchema.violations(r.output()))
                .as("Ausgabe muss PowerPoint ohne Reparatur öffnen können").isEmpty();

        // Folien 1 bis 5; je Folienkopie (Folgefolien, Anteilsklassen) ein eigenes Ergebnis desselben Bindings
        assertThat(r.report().bindings().stream().map(BindingResult::shape).distinct().limit(11).toList())
                .containsExactly("txt_as_of_date", "txt_fund_name", "txt_footer", "tbl_key_figures",
                        "chart_performance", "chart_risk", "txt_positions", "light_status", "bar_ratio",
                        "txt_ratio", "txt_comment");
        assertThat(r.report().bindings()).filteredOn(b -> b.status() != BindingStatus.OK)
                .extracting(BindingResult::shape, BindingResult::status).containsExactly(
                        org.assertj.core.groups.Tuple.tuple("tbl_key_figures", BindingStatus.WARNING),
                        org.assertj.core.groups.Tuple.tuple("txt_comment", BindingStatus.SKIPPED),
                        org.assertj.core.groups.Tuple.tuple("tbl_annual_returns", BindingStatus.WARNING),
                        org.assertj.core.groups.Tuple.tuple("tbl_performance", BindingStatus.WARNING));
        assertThat(r.report().status()).isEqualTo(BindingStatus.WARNING);
        assertThat(result(r, "tbl_key_figures").messages()).first().asString()
                .isEqualTo("Vorlage hat 2 Datenzeile(n), Abfrage lieferte 3; 1 Zeile(n) ergänzt");
        assertThat(result(r, "tbl_key_figures").rows()).isEqualTo(3);
        assertThat(result(r, "tbl_key_figures").source()).isEqualTo("funddata");
        assertThat(result(r, "txt_footer").slides()).startsWith(2, 3, 4, 5);

        try (XMLSlideShow show = open(r.output())) {
            ShapeIndex index = ShapeIndex.of(show);
            assertThat(text(index, "txt_fund_name", 0)).isEqualTo("Global Equity Fund (EUR)");
            assertThat(text(index, "txt_as_of_date", 0)).isEqualTo("Monthly report as of October 31, 2026");
            assertThat(text(index, "txt_footer", 2)).isEqualTo("Global Equity Fund · As of Oct 31, 2026");
            assertThat(text(index, "txt_comment", 0)).startsWith("Fund management commentary");

            var table = TableXml.table((XSLFTable) index.find("tbl_key_figures").getFirst().shape());
            assertThat(TableXml.rows(table)).extracting(row -> row.getTcList().stream()
                    .map(TableXml::cellText).toList()).containsExactly(
                    List.of("Key figure", "Month", "Year to date"),
                    List.of("Performance", "1.23 %", "6.42 %"),
                    List.of("Volatility", "4.10 %", "3.88 %"),
                    List.of("Max. Drawdown", "-2.10 %", "-5.30 %"));

            var chart = ((XSLFGraphicFrame) index.find("chart_performance").getFirst().shape()).getChart();
            var series = ChartXml.series(chart);
            // Datumsachse: Kategorien bleiben Datumswerte (Excel-Seriennummern); Werte auf 100 indexiert
            assertThat(series.getFirst().cat().getNumRef().getNumCache().getPtList())
                    .extracting(pt -> org.apache.poi.ss.usermodel.DateUtil.getLocalDateTime(
                            Double.parseDouble(pt.getV())).toLocalDate().toString())
                    .containsExactly("2026-08-31", "2026-09-30", "2026-10-31");
            assertThat(series.get(1).val().getNumRef().getNumCache().getPtList())
                    .extracting(pt -> pt.getV()).containsExactly("100", "100.8", "101.1");
            // "axis": { "scale": "data" }: Achse aus den Werten statt der Vorlage
            var valAx = ChartXml.valueAxis(chart);
            assertThat(valAx.getScaling().getMin().getVal()).isBetween(90.0, 100.0);
            assertThat(valAx.getScaling().getMax().getVal()).isBetween(101.1, 115.0);
            assertThat(valAx.getNumFmt().getFormatCode()).isEqualTo("0");
        }

        JsonNode json = new ConfigLoader().mapper().readTree(r.reportFile().toFile());
        assertThat(json.get("presentation").asText()).isEqualTo("Fund Monthly Report");
        assertThat(json.get("parameters").get("asOfDate").asText()).isEqualTo("31.10.2026");
        assertThat(json.get("startedAt").asText()).isEqualTo("2026-11-18T08:00:00Z");
        // feste Werte aus den Systemeigenschaften der Tests (buildSrc)
        assertThat(json.get("user").asText()).isEqualTo("MUSTER\\mmuster");
        assertThat(json.get("host").asText()).isEqualTo("PC-4711");
        assertThat(json.has("startedBy")).isFalse();
        JsonNode kpi = java.util.stream.StreamSupport.stream(json.get("bindings").spliterator(), false)
                .filter(n -> n.get("shape").asText().equals("tbl_key_figures")).findFirst().orElseThrow();
        assertThat(kpi.get("query").asText()).contains("FROM fund_kpi");
        assertThat(kpi.get("status").asText()).isEqualTo("WARNING");
        try (var files = Files.list(out)) {
            assertThat(files.map(f -> f.getFileName().toString())).as("keine temporären Dateien")
                    .containsExactlyInAnyOrder("MonthlyReport_F001_2026-10-31.pptx",
                            "MonthlyReport_F001_2026-10-31.report.json");
        }
        assertThat(r.report().toText()).containsPattern("\\[Warnung] +tbl_key_figures").containsPattern("\\[Übersprungen] +txt_comment")
                .contains("Gestartet: MUSTER\\mmuster @ PC-4711");
    }

    @Test
    void failingBindingKeepsTemplateShapeAndRunContinues() throws Exception {
        var bindings = new ArrayList<>(example.config().bindings());
        bindings.set(1, new BindingConfig("txt_fund_name", BindingType.TEXT, "funddata",
                "SELECT gibt_es_nicht FROM fund", null, null, null, false));
        bindings.add(new BindingConfig("txt_tippfehler", BindingType.TEXT, null, null, null, null, null, false));
        bindings.set(4, new BindingConfig("chart_performance", BindingType.CHART, "funddata",
                "SELECT nav_date, fund_id AS nav FROM fund_performance", 
                new com.pptupdater.core.config.ChartMapping("nav_date", List.of("nav")), null, null, false));
        var p = withBindings(bindings);

        RunResult r = run(p, PARAMS);

        assertThat(r.report().status()).isEqualTo(BindingStatus.ERROR);
        assertThat(result(r, "txt_fund_name").status()).isEqualTo(BindingStatus.ERROR);
        assertThat(result(r, "txt_fund_name").messages().getFirst()).startsWith("Abfrage fehlgeschlagen:");
        assertThat(result(r, "txt_tippfehler").messages())
                .containsExactly("Shape 'txt_tippfehler' nicht in der Vorlage gefunden");
        assertThat(result(r, "chart_performance").messages().getFirst())
                .isEqualTo("Wert 'F001' in Zeile 1, Spalte 'nav' ist keine Zahl");
        assertThat(result(r, "txt_as_of_date").status()).isEqualTo(BindingStatus.OK);

        try (XMLSlideShow show = open(r.output())) {
            ShapeIndex index = ShapeIndex.of(show);
            assertThat(text(index, "txt_fund_name", 0)).isEqualTo("{fund_name} ({currency})");
            assertThat(text(index, "txt_as_of_date", 0)).isEqualTo("Monthly report as of October 31, 2026");
            var chart = ((XSLFGraphicFrame) index.find("chart_performance").getFirst().shape()).getChart();
            assertThat(ChartXml.series(chart).getFirst().cat().getNumRef().getNumCache().getPtList()).hasSize(6);
        }
    }

    @Test
    void reportsProgressPerBinding() throws Exception {
        List<String> events = new ArrayList<>();
        updater.run(new RunRequest(example, dataSources, PARAMS, out), new com.pptupdater.core.run.RunListener() {
            @Override
            public void bindingStarted(int index, int total, BindingConfig binding) {
                events.add("start " + index + "/" + total + " " + binding.shape());
            }

            @Override
            public void bindingFinished(int index, int total, BindingResult result) {
                events.add("ende " + index + " " + result.status());
            }
        });
        int total = example.config().bindings().size();
        assertThat(events).hasSize(2 * total).startsWith("start 0/" + total + " txt_as_of_date", "ende 0 OK")
                .contains("start 10/" + total + " txt_comment", "ende 10 SKIPPED")
                .contains("start " + (total - 1) + "/" + total + " " + example.config().bindings().getLast().shape());
    }

    @Test
    void dryRunExecutesBindingsButWritesNothing() throws Exception {
        RunResult r = updater.dryRun(new RunRequest(example, dataSources, PARAMS, out), RunListener.NONE);

        assertThat(r.reportFile()).isNull();
        assertThat(r.output()).isEqualTo(out.resolve("MonthlyReport_F001_2026-10-31.pptx"));
        RunResult real = run(example, PARAMS);
        assertThat(r.report().bindings()).hasSameSizeAs(real.report().bindings());
        assertThat(r.report().status()).isEqualTo(real.report().status());
        assertThat(out.resolve("MonthlyReport_F001_2026-10-31.pptx")).exists();
        Files.delete(out.resolve("MonthlyReport_F001_2026-10-31.pptx"));
        Files.delete(out.resolve("MonthlyReport_F001_2026-10-31.report.json"));
        updater.dryRun(new RunRequest(example, dataSources, PARAMS, out), RunListener.NONE);
        assertThat(out).isEmptyDirectory();
    }

    @Test
    void resolvesRelativeDateWithClockAndShowsItInReport() throws Exception {
        RunResult r = run(example, Map.of("asOfDate", "monatsende(-1)", "fundId", "F001"));

        assertThat(r.output().getFileName()).hasToString("MonthlyReport_F001_2026-10-31.pptx");
        assertThat(r.report().parameters()).containsEntry("asOfDate", "monatsende(-1) = 31.10.2026");
    }

    @Test
    void usesDefaultsForMissingParameters() throws Exception {
        var c = example.config();
        var withDefaults = new LoadedPresentation(new PresentationConfig(c.name(), c.template(), c.output(),
                c.parameters(), c.bindings(), c.series(), c.locale(), c.checks(), c.append(), c.properties(),
                c.markFinal(), c.protection(), c.colors(), Map.of("asOfDate", "monatsende(-1)", "fundId", "F001")),
                example.configFile());

        RunResult r = run(withDefaults, Map.of());
        assertThat(r.output().getFileName()).hasToString("MonthlyReport_F001_2026-10-31.pptx");
        assertThat(r.report().parameters()).containsEntry("asOfDate", "monatsende(-1) = 31.10.2026");
        // angegebene Werte haben Vorrang
        assertThat(run(withDefaults, Map.of("asOfDate", "31.10.2026")).report().parameters())
                .containsEntry("asOfDate", "31.10.2026").containsEntry("fundId", "F001");
    }

    @Test
    void slideBindingRemovesSlideWhenQueryIsEmpty() throws Exception {
        var bindings = new ArrayList<>(example.config().bindings());
        bindings.add(new BindingConfig("chart_risk", BindingType.SLIDE, "risk",
                "SELECT share FROM risk_allocation WHERE fund_id = :fundId AND as_of = :asOfDate AND share > 1",
                null, null, null, false));
        bindings.add(new BindingConfig("tbl_key_figures", BindingType.SLIDE, "funddata",
                "SELECT COUNT(*) FROM fund_kpi WHERE fund_id = :fundId", null, null, null, false));
        int slidesBefore;
        try (var normal = open(run(withBindings(example.config().bindings()), PARAMS).output())) {
            slidesBefore = normal.getSlides().size();
        }

        RunResult r = run(withBindings(bindings), PARAMS);

        var slideResults = r.report().bindings().stream()
                .filter(b -> b.type() == BindingType.SLIDE && b.shape().equals("chart_risk")).toList();
        assertThat(slideResults.getFirst().messages()).anySatisfy(m -> assertThat(m)
                .endsWith("entfernt: Abfrage lieferte keine Zeilen"));
        assertThat(r.report().bindings().getLast().messages()).anySatisfy(m -> assertThat(m).endsWith("bleibt"));
        try (var output = open(r.output())) {
            assertThat(output.getSlides()).hasSize(slidesBefore - 1);
            assertThat(ShapeIndex.of(output).find("chart_risk")).isEmpty();
            assertThat(ShapeIndex.of(output).find("tbl_key_figures")).isNotEmpty();
        }
    }

    @Test
    void slideBindingsMustNotRemoveEverySlide() {
        var bindings = new ArrayList<>(example.config().bindings());
        bindings.add(new BindingConfig("txt_footer", BindingType.SLIDE, "funddata",
                "SELECT COUNT(*) FROM fund WHERE fund_id = 'XX'", null, null, null, false));
        bindings.add(new BindingConfig("txt_as_of_date", BindingType.SLIDE, "funddata",
                "SELECT COUNT(*) FROM fund WHERE fund_id = 'XX'", null, null, null, false));

        assertThatThrownBy(() -> run(withBindings(bindings), PARAMS)).isInstanceOf(RunException.class)
                .hasMessageContaining("Folien-Bindings würden alle Folien entfernen");
        assertThat(out).isEmptyDirectory();
    }

    @Test
    void slideBindingTreatsZeroFalseAndNeinAsRemove() {
        for (Object value : java.util.Arrays.asList(null, 0, java.math.BigDecimal.ZERO, false, "no", " ", "0")) {
            assertThat(com.pptupdater.core.binding.SlideBinderAccess.truthy(value)).as(String.valueOf(value)).isFalse();
        }
        for (Object value : List.of(1, new java.math.BigDecimal("0.5"), true, "yes", "F001")) {
            assertThat(com.pptupdater.core.binding.SlideBinderAccess.truthy(value)).as(String.valueOf(value)).isTrue();
        }
    }

    @Test
    void readsQueryFromFileRelativeToConfiguration() throws Exception {
        Path cfg = Files.createDirectories(out.resolve("cfg/sql"));
        Files.writeString(cfg.resolve("name.sql"), "SELECT fund_name, currency\nFROM fund WHERE fund_id = :fundId");
        var c = example.config();
        var bindings = new ArrayList<>(c.bindings());
        bindings.set(1, new BindingConfig("txt_fund_name", BindingType.TEXT, "funddata", null, null, null, null,
                false, null, "sql/name.sql"));
        var p = new LoadedPresentation(new PresentationConfig(c.name(), example.templatePath().toString(), c.output(),
                c.parameters(), bindings), out.resolve("cfg/p.json"));

        RunResult r = run(p, PARAMS);

        assertThat(result(r, "txt_fund_name").status()).isEqualTo(BindingStatus.OK);
        assertThat(result(r, "txt_fund_name").query()).isEqualTo(
                "SELECT fund_name, currency\nFROM fund WHERE fund_id = :fundId");

        Files.delete(cfg.resolve("name.sql"));
        assertThatThrownBy(() -> run(p, PARAMS)).isInstanceOf(RunException.class)
                .hasMessageContaining("Binding 'txt_fund_name': Abfrage-Datei nicht lesbar");
    }

    private LoadedPresentation withChecks(com.pptupdater.core.config.CheckConfig... checks) {
        var c = example.config();
        return new LoadedPresentation(new PresentationConfig(c.name(), c.template(), c.output(), c.parameters(),
                c.bindings(), null, c.locale(), List.of(checks)), example.configFile());
    }

    @Test
    void recordsOriginOfEveryValueAndChecksumOfData() throws Exception {
        RunResult r = run(example, PARAMS);

        assertThat(result(r, "txt_fund_name").origins()).containsExactly(
                new com.pptupdater.core.run.ValueOrigin("{fund_name}", "Global Equity Fund", "Spalte FUND_NAME, Zeile 1"),
                new com.pptupdater.core.run.ValueOrigin("{currency}", "EUR", "Spalte CURRENCY, Zeile 1"));
        assertThat(result(r, "txt_as_of_date").origins()).containsExactly(
                new com.pptupdater.core.run.ValueOrigin("{asOfDate:MMMM d, yyyy}", "October 31, 2026",
                        "Parameter asOfDate"));
        assertThat(result(r, "txt_as_of_date").dataSha256()).isNull();
        assertThat(result(r, "tbl_key_figures").dataSha256()).hasSize(64)
                .isEqualTo(result(run(example, PARAMS), "tbl_key_figures").dataSha256());
        assertThat(Files.readString(r.reportFile())).contains("\"origins\"").contains("\"dataSha256\"");
    }

    @Test
    void exampleChecksPass() throws Exception {
        RunResult r = run(example, PARAMS);
        assertThat(r.report().checks()).extracting(com.pptupdater.core.run.CheckResult::status)
                .containsExactly(BindingStatus.OK, BindingStatus.OK);
        assertThat(r.report().checks().getFirst().messages()).containsExactly("Bestanden");
    }

    @Test
    void nonBlockingCheckWithFindingsGivesWarning() throws Exception {
        var p = withChecks(new com.pptupdater.core.config.CheckConfig("Kennzahlen nicht negativ", "funddata",
                "SELECT label, value_month FROM fund_kpi WHERE fund_id = :fundId AND value_month < 0", null, false));

        RunResult r = run(p, PARAMS);

        var check = r.report().checks().getFirst();
        assertThat(check.status()).isEqualTo(BindingStatus.WARNING);
        assertThat(check.rows()).isEqualTo(1);
        assertThat(check.messages()).containsExactly("1 Befund", "LABEL = Max. Drawdown, VALUE_MONTH = -0.02");
        assertThat(r.report().status()).isEqualTo(BindingStatus.WARNING);
        assertThat(r.report().toText()).contains("Prüfungen:\n  [Warnung]       Kennzahlen nicht negativ");
    }

    @Test
    void blockingCheckPreventsRunAndWritesNothing() {
        var p = withChecks(new com.pptupdater.core.config.CheckConfig("Stichtag geladen", "funddata",
                "SELECT :asOfDate AS asOfDate WHERE NOT EXISTS (SELECT 1 FROM fund_performance WHERE nav_date = :asOfDate)",
                null, true));

        assertThatThrownBy(() -> run(p, Map.of("asOfDate", "30.06.2026", "fundId", "F001")))
                .isInstanceOf(RunException.class)
                .hasMessageContaining("Prüfung 'Stichtag geladen' verhindert den Lauf: 1 Befund; ASOFDATE = Jun 30, 2026");
        assertThat(out).isEmptyDirectory();
    }

    @Test
    void cancelledRunWritesNothing() {
        var cancellation = com.pptupdater.core.run.Cancellation.none();
        assertThatThrownBy(() -> updater.run(new RunRequest(example, dataSources, PARAMS, out),
                new com.pptupdater.core.run.RunListener() {
                    @Override
                    public void bindingFinished(int index, int total, BindingResult result) {
                        if (index == 1) {
                            cancellation.cancel();
                        }
                    }
                }, cancellation))
                .isInstanceOf(RunException.class)
                .hasMessageContaining("Lauf abgebrochen");
        assertThat(out.resolve("MonthlyReport_F001_2026-10-31.pptx")).doesNotExist();
        assertThat(out.resolve("MonthlyReport_F001_2026-10-31.report.json")).doesNotExist();
    }

    @Test
    void suggestsShapeNameWithDifferentCase() throws Exception {
        var p = withBindings(List.of(
                new BindingConfig("TXT_As_Of_Date", BindingType.TEXT, null, null, null, null, null, false)));
        assertThat(result(run(p, PARAMS), "TXT_As_Of_Date").messages()).containsExactly(
                "Shape 'TXT_As_Of_Date' nicht in der Vorlage gefunden; gemeint ist vielleicht 'txt_as_of_date'");
    }

    @Test
    void unreachableDataSourceFailsOnlyItsBindings() throws Exception {
        dataSources = new DataSourcesConfig(List.of(dataSources.datasources().get(0),
                new DataSourceConfig("risk", null, "jdbc:h2:mem:x", "sa", "PPT_TEST_NICHT_GESETZT_42", null),
                dataSources.datasources().get(2), dataSources.datasources().get(3)))
                .withLibrary(com.pptupdater.core.testsupport.ExampleLibrary.of());

        RunResult r = run(example, PARAMS);

        assertThat(result(r, "chart_risk").status()).isEqualTo(BindingStatus.ERROR);
        assertThat(result(r, "chart_risk").messages().getFirst()).isEqualTo("Abfrage fehlgeschlagen:"
                + " Umgebungsvariable PPT_TEST_NICHT_GESETZT_42 mit dem Passwort für Datenquelle 'risk'"
                + " ist nicht gesetzt");
        assertThat(result(r, "chart_performance").status()).isEqualTo(BindingStatus.OK);
    }

    @Test
    void rejectsInvalidParametersBeforeAnythingHappens() {
        assertThatThrownBy(() -> run(example, Map.of("asOfDate", "31.13.2026", "fund", "F001")))
                .isInstanceOf(RunException.class)
                .satisfies(e -> assertThat(((RunException) e).problems()).containsExactly(
                        "Parameter 'asOfDate': '31.13.2026' ist kein gültiges Datum (erwartet 2026-10-31,"
                                + " 31.10.2026 oder z. B. endOfMonth(-1))",
                        "Parameter 'fundId' fehlt",
                        "Parameter 'fund' ist für diese Präsentation nicht definiert; erlaubt: [asOfDate, fundId]"));
        assertThat(out).isEmptyDirectory();
    }

    @Test
    void rejectsInvalidConfiguration() {
        var p = withBindings(List.of(
                new BindingConfig("x", BindingType.TABLE, "unbekannt", "SELECT 1", null, null, null, false)));
        assertThatThrownBy(() -> run(p, PARAMS))
                .isInstanceOf(RunException.class)
                .hasMessage("Binding 'x': Datenquelle 'unbekannt' ist nicht definiert");
    }

    @Test
    void neverOverwritesTemplate() throws Exception {
        Path dir = Files.createDirectories(out.resolve("cfg"));
        Files.copy(example.templatePath(), dir.resolve("t.pptx"));
        // Gleicher Pfad, andere Schreibweise: fällt erst bei der Auflösung in der Engine auf
        var config = new PresentationConfig("P", "t.pptx", "./t.pptx", Map.of(), List.of());
        var p = new LoadedPresentation(config, dir.resolve("p.json"));
        assertThatThrownBy(() -> updater.run(new RunRequest(p, dataSources, Map.of(), null)))
                .isInstanceOf(RunException.class)
                .hasMessageStartingWith("Ausgabe würde die Vorlage überschreiben");
    }

    @Test
    void reportsMissingTemplate() {
        var config = new PresentationConfig("P", "fehlt.pptx", "o.pptx", Map.of(), List.of());
        var p = new LoadedPresentation(config, out.resolve("p.json"));
        assertThatThrownBy(() -> run(p, Map.of()))
                .isInstanceOf(RunException.class)
                .hasMessageStartingWith("Vorlage nicht gefunden");
    }

    @Test
    void secondRunOverwritesPreviousOutput() throws Exception {
        run(example, PARAMS);
        RunResult second = run(example, PARAMS);
        assertThat(second.output()).exists();
        try (var files = Files.list(out)) {
            assertThat(files).hasSize(2);
        }
    }

    private LoadedPresentation withBindings(List<BindingConfig> bindings) {
        var c = example.config();
        return new LoadedPresentation(new PresentationConfig(c.name(), c.template(), c.output(), c.parameters(),
                bindings, null, c.locale()), example.configFile());
    }
}
