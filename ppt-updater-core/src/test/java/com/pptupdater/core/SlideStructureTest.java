package com.pptupdater.core;

import static org.assertj.core.api.Assertions.assertThat;

import com.pptupdater.core.config.AppendConfig;
import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.config.BindingType;
import com.pptupdater.core.config.ChartMapping;
import com.pptupdater.core.config.ConfigLoader;
import com.pptupdater.core.config.DataSourceConfig;
import com.pptupdater.core.config.DataSourcesConfig;
import com.pptupdater.core.config.LoadedPresentation;
import com.pptupdater.core.config.PresentationConfig;
import com.pptupdater.core.config.SlideMode;
import com.pptupdater.core.data.DataSources;
import com.pptupdater.core.pptx.ChartXml;
import com.pptupdater.core.pptx.ShapeIndex;
import com.pptupdater.core.run.BindingStatus;
import com.pptupdater.core.run.RunRequest;
import com.pptupdater.core.run.RunResult;
import com.pptupdater.core.testsupport.TestDecks;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFGraphicFrame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Folien vervielfältigen, ausblenden, verschieben und anhängen (Ende-zu-Ende mit der Beispielvorlage). */
class SlideStructureTest {

    private static final Path EXAMPLES = Path.of("..", "examples");
    private static final Map<String, String> PARAMS = Map.of("stichtag", "31.10.2026", "fundId", "F001");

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
            st.execute("RUNSCRIPT FROM '" + EXAMPLES.resolve("beispiel-datenbank.sql").toAbsolutePath().toString()
                    .replace('\\', '/') + "'");
        }
        dataSources = new DataSourcesConfig(List.of(
                new DataSourceConfig("fondsdaten", null, url, null, null, null),
                new DataSourceConfig("risiko", null, url, null, null, null),
                new DataSourceConfig("renditen", null, url, null, null, null),
                new DataSourceConfig("ziele", null, url, null, null, null)));
        example = new ConfigLoader().loadPresentation(EXAMPLES.resolve("monatsreport.json"));
    }

    @AfterEach
    void tearDown() throws Exception {
        db.close();
    }

    private RunResult run(List<BindingConfig> bindings, List<AppendConfig> append) throws Exception {
        var c = example.config();
        var config = new PresentationConfig(c.name(), c.template(), c.output(), c.parameters(), bindings, null,
                null, null, append);
        return updater.run(new RunRequest(new LoadedPresentation(config, example.configFile()), dataSources, PARAMS,
                out));
    }

    private static BindingConfig slide(String shape, SlideMode mode, String query) {
        return new BindingConfig(shape, BindingType.SLIDE, "risiko", query, null, null, null, false, null, null,
                null, null, mode, null);
    }

    private static XMLSlideShow open(Path file) throws Exception {
        try (InputStream in = Files.newInputStream(file)) {
            return new XMLSlideShow(in);
        }
    }

    private static int slideCount() throws Exception {
        try (var template = open(EXAMPLES.resolve("Monatsreport_Template.pptx"))) {
            return template.getSlides().size();
        }
    }

    @Test
    void repeatsSlidePerRowWithRowValuesAsParameters() throws Exception {
        List<BindingConfig> bindings = new ArrayList<>();
        // eine Risikofolie je Fonds mit Risikodaten; der Chart nutzt die Spalte fund_id der Zeile
        bindings.add(slide("chart_risiko", SlideMode.REPEAT,
                "SELECT DISTINCT fund_id FROM risk_allocation ORDER BY fund_id"));
        bindings.add(new BindingConfig("chart_risiko", BindingType.CHART, "risiko",
                "SELECT risk_class, share FROM risk_allocation WHERE fund_id = :fund_id AND as_of = :stichtag",
                new ChartMapping("risk_class", List.of("share")), null, null, false));

        RunResult r = run(bindings, null);

        assertThat(r.report().bindings().getFirst().messages()).anySatisfy(m -> assertThat(m)
                .contains("2 Folien, eine je Zeile"));
        var chartResults = r.report().bindings().stream().filter(b -> b.type() == BindingType.CHART).toList();
        assertThat(chartResults).hasSize(2).allSatisfy(b -> assertThat(b.status()).isEqualTo(BindingStatus.OK));
        assertThat(chartResults.get(0).rows()).isEqualTo(6);
        assertThat(chartResults.get(1).rows()).isEqualTo(5);
        try (var output = open(r.output())) {
            assertThat(output.getSlides()).hasSize(slideCount() + 1);
            var charts = ShapeIndex.of(output).find("chart_risiko");
            assertThat(charts).hasSize(2);
            var first = ((XSLFGraphicFrame) charts.get(0).shape()).getChart();
            var second = ((XSLFGraphicFrame) charts.get(1).shape()).getChart();
            assertThat(first.getPackagePart().getPartName()).isNotEqualTo(second.getPackagePart().getPartName());
            assertThat(ChartXml.series(first).getFirst().cat().getStrRef().getStrCache().sizeOfPtArray()).isEqualTo(6);
            assertThat(ChartXml.series(second).getFirst().cat().getStrRef().getStrCache().sizeOfPtArray()).isEqualTo(5);
            // Kopie direkt hinter dem Original
            assertThat(charts.get(1).slideNumber()).isEqualTo(charts.get(0).slideNumber() + 1);
        }
    }

    @Test
    void repeatWithoutRowsRemovesSlide() throws Exception {
        RunResult r = run(List.of(slide("chart_risiko", SlideMode.REPEAT,
                "SELECT fund_id FROM risk_allocation WHERE share > 5")), null);
        try (var output = open(r.output())) {
            assertThat(output.getSlides()).hasSize(slideCount() - 1);
        }
    }

    /** Tabellen-Binding mit Folgefolien (die Vorlagentabelle hat 2 Datenzeilen). */
    private static BindingConfig pagedTable(String query, int rowsPerSlide) {
        return new BindingConfig("tbl_kennzahlen", BindingType.TABLE, "fondsdaten", query, null, null, null, false,
                null, null, null, null, null, null, null, null, null, null, null, false, null, null, null, null, null,
                rowsPerSlide);
    }

    /** Beispielvorlage mit Titel „Kennzahlen ({seite}/{seiten})“ auf der Tabellenfolie. */
    private RunResult runPaged(String query, int rowsPerSlide) throws Exception {
        Path template = out.resolve("vorlage.pptx");
        try (var show = open(EXAMPLES.resolve("Monatsreport_Template.pptx"))) {
            var title = (org.apache.poi.xslf.usermodel.XSLFTextShape) ShapeIndex.of(show).find("titel").stream()
                    .filter(s -> s.slideNumber() == 2).findFirst().orElseThrow().shape();
            title.setText("Kennzahlen ({seite}/{seiten})");
            title.getTextParagraphs().getFirst().addLineBreak();     // Zeilenumbruch muss die Kopie überstehen
            Files.write(template, TestDecks.bytes(show));
        }
        var c = example.config();
        var config = new PresentationConfig(c.name(), template.toString(), c.output(), c.parameters(), List.of(
                pagedTable(query, rowsPerSlide),
                new BindingConfig("titel", BindingType.TEXT, null, null, null, null, null, false)), null, null, null,
                null);
        return updater.run(new RunRequest(new LoadedPresentation(config, example.configFile()), dataSources, PARAMS,
                out));
    }

    private static List<String> titles(XMLSlideShow show) {
        return ShapeIndex.of(show).find("titel").stream()
                .map(s -> ((org.apache.poi.xslf.usermodel.XSLFTextShape) s.shape()).getText()).toList();
    }

    @Test
    void distributesLongTableOverFollowingSlides() throws Exception {
        RunResult r = runPaged("SELECT 'Zeile ' || X AS label, X AS m, X * 2 AS y FROM SYSTEM_RANGE(1, 5)", 2);

        var table = r.report().bindings().stream().filter(b -> b.type() == BindingType.TABLE).toList();
        assertThat(table).hasSize(3).allSatisfy(b -> {
            assertThat(b.status()).as(b.messages().toString()).isEqualTo(BindingStatus.OK);
        });
        assertThat(table).extracting(b -> b.rows()).containsExactly(2, 2, 1);
        try (var output = open(r.output())) {
            assertThat(output.getSlides()).hasSize(slideCount() + 2);
            var tables = ShapeIndex.of(output).find("tbl_kennzahlen");
            assertThat(tables).extracting(t -> t.slideNumber()).containsExactly(2, 3, 4);
            var last = (org.apache.poi.xslf.usermodel.XSLFTable) tables.get(2).shape();
            assertThat(last.getRows()).hasSize(2);
            assertThat(last.getCell(1, 0).getText()).isEqualTo("Zeile 5");
            assertThat(((org.apache.poi.xslf.usermodel.XSLFTable) tables.get(1).shape()).getCell(1, 0).getText())
                    .isEqualTo("Zeile 3");
            assertThat(titles(output)).contains("Kennzahlen (1/3)\n", "Kennzahlen (2/3)\n", "Kennzahlen (3/3)\n");
            for (var t : ShapeIndex.of(output).find("titel")) {
                var xml = ((org.apache.poi.xslf.usermodel.XSLFTextShape) t.shape()).getXmlObject().xmlText();
                assertThat(xml).as("Folie %d", t.slideNumber()).doesNotContainPattern("<a:r>(?:(?!</a:r>).)*?<a:rPr[^>]*/></a:r>");
            }
        }
    }

    @Test
    void pagedTableThatFitsStaysOnOneSlide() throws Exception {
        RunResult r = runPaged("SELECT 'Zeile ' || X AS label, X AS m, X AS y FROM SYSTEM_RANGE(1, 2)", 30);
        assertThat(r.report().bindings().getFirst().status()).isEqualTo(BindingStatus.OK);
        try (var output = open(r.output())) {
            assertThat(output.getSlides()).hasSize(slideCount());
            assertThat(titles(output)).contains("Kennzahlen (1/1)\n");
        }
    }

    @Test
    void hidesAndMovesSlides() throws Exception {
        RunResult r = run(List.of(
                slide("chart_risiko", SlideMode.HIDE, "SELECT COUNT(*) FROM risk_allocation WHERE share > 5"),
                slide("tbl_kennzahlen", SlideMode.MOVE, "SELECT 1")), null);

        assertThat(r.report().bindings()).allSatisfy(b -> assertThat(b.status()).isEqualTo(BindingStatus.OK));
        try (var output = open(r.output())) {
            var index = ShapeIndex.of(output);
            assertThat(index.find("tbl_kennzahlen").getFirst().slideNumber()).isEqualTo(1);
            var risk = (org.apache.poi.xslf.usermodel.XSLFSlide) index.find("chart_risiko").getFirst().shape().getSheet();
            assertThat(risk.isHidden()).isTrue();
            assertThat(output.getSlides()).hasSize(slideCount());
        }
    }

    @Test
    void appendsSlidesFromAnotherFile() throws Exception {
        Path appendix = out.resolve("anhang.pptx");
        try (XMLSlideShow deck = new XMLSlideShow()) {
            TestDecks.textBox(deck.createSlide(), "txt_a", "Erste Folie");
            TestDecks.textBox(deck.createSlide(), "txt_disclaimer", "Rechtliche Hinweise");
            Files.write(appendix, TestDecks.bytes(deck));
        }
        RunResult r = run(List.of(), List.of(new AppendConfig(appendix.toString(), "2")));
        try (var output = open(r.output())) {
            assertThat(output.getSlides()).hasSize(slideCount() + 1);
            var disclaimer = ShapeIndex.of(output).find("txt_disclaimer");
            assertThat(disclaimer).singleElement().satisfies(s -> assertThat(s.slideNumber())
                    .isEqualTo(slideCount() + 1));
            assertThat(ShapeIndex.of(output).find("txt_a")).isEmpty();
        }
    }
}
