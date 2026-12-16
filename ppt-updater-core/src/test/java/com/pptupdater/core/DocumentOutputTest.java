package com.pptupdater.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pptupdater.core.binding.BindingData;
import com.pptupdater.core.binding.BindingReport;
import com.pptupdater.core.binding.TextBinder;
import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.config.BindingType;
import com.pptupdater.core.config.ConfigLoader;
import com.pptupdater.core.config.DataSourceConfig;
import com.pptupdater.core.config.DataSourcesConfig;
import com.pptupdater.core.config.DocumentProperties;
import com.pptupdater.core.config.LoadedPresentation;
import com.pptupdater.core.config.PresentationConfig;
import com.pptupdater.core.config.ProtectionConfig;
import com.pptupdater.core.data.DataSources;
import com.pptupdater.core.format.ValueFormatter;
import com.pptupdater.core.pptx.Encryption;
import com.pptupdater.core.pptx.ShapeIndex;
import com.pptupdater.core.run.RunException;
import com.pptupdater.core.run.RunRequest;
import com.pptupdater.core.run.RunResult;
import com.pptupdater.core.testsupport.TestDecks;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.opc.PackagingURIHelper;
import org.apache.poi.openxml4j.opc.TargetMode;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.xmlbeans.XmlCursor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Paket J: Dokumenteigenschaften, abgeschlossen, Kennwortschutz, .potx-Vorlagen, SmartArt-Text. */
class DocumentOutputTest {

    private static final Path EXAMPLES = Path.of("..", "examples");
    private static final Map<String, String> PARAMS = Map.of("stichtag", "31.10.2026", "fundId", "F001");

    @TempDir
    Path out;

    private Connection db;
    private DataSourcesConfig dataSources;
    private LoadedPresentation example;
    private final PptUpdater updater = new PptUpdater(DataSources::new,
            Clock.fixed(Instant.parse("2026-11-18T08:00:00Z"), ZoneId.of("Europe/Vienna")))
            .withEnvironment(Map.of("REPORT_PW", "geheim-123")::get);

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
                new DataSourceConfig("ziele", null, url, null, null, null)))
                .withLibrary(com.pptupdater.core.testsupport.ExampleLibrary.of());
        example = new ConfigLoader().loadPresentation(EXAMPLES.resolve("monatsreport.json"));
    }

    @AfterEach
    void tearDown() throws Exception {
        db.close();
    }

    private RunResult run(String template, DocumentProperties properties, boolean markFinal,
                          ProtectionConfig protection) throws Exception {
        var c = example.config();
        var config = new PresentationConfig(c.name(), template, c.output(), c.parameters(), c.bindings(), null, null,
                null, null, properties, markFinal, protection);
        return updater.run(new RunRequest(new LoadedPresentation(config, example.configFile()), dataSources, PARAMS,
                out));
    }

    @Test
    void writesDocumentPropertiesAndMarksFinal() throws Exception {
        RunResult r = run(example.config().template(), new DocumentProperties("Monatsreport {fundId}", null,
                "Reporting", "Fonds, {stichtag}", null, null, Map.of("Stichtag", "{stichtag}", "Fonds", "{fundId}")),
                true, null);
        try (OPCPackage pkg = OPCPackage.open(r.output().toFile()); XMLSlideShow show = new XMLSlideShow(pkg)) {
            var props = show.getProperties();
            assertThat(props.getCoreProperties().getTitle()).isEqualTo("Monatsreport F001");
            assertThat(props.getCoreProperties().getCreator()).isEqualTo("Reporting");
            assertThat(props.getCoreProperties().getKeywords()).isEqualTo("Fonds, 31.10.2026");
            assertThat(props.getCoreProperties().getContentStatus()).isEqualTo("Final");
            assertThat(props.getCustomProperties().getProperty("Stichtag").getLpwstr()).isEqualTo("31.10.2026");
            assertThat(props.getCustomProperties().getProperty("_MarkAsFinal").getBool()).isTrue();
        }
    }

    @Test
    void presentationColorsOverrideCentralColors() throws Exception {
        var c = example.config();
        var config = new PresentationConfig(c.name(), c.template(), c.output(), c.parameters(), c.bindings(), null,
                null, null, null, null, false, null,
                new com.pptupdater.core.config.ColorConfig(Map.of("benchmark-farbe", "112233"), null,
                        Map.of("Benchmark", "benchmark-farbe"), null));
        var central = dataSources.withColors(new com.pptupdater.core.config.ColorConfig(Map.of("ci-grau", "AAAAAA"),
                null, Map.of("Benchmark", "ci-grau", "Fonds", "ci-grau"), null));
        RunResult r = updater.run(new RunRequest(new LoadedPresentation(config, example.configFile()), central,
                PARAMS, out));
        try (InputStream in = Files.newInputStream(r.output()); XMLSlideShow show = new XMLSlideShow(in)) {
            var chart = ((org.apache.poi.xslf.usermodel.XSLFGraphicFrame) ShapeIndex.of(show)
                    .find("chart_performance").getFirst().shape()).getChart();
            var series = com.pptupdater.core.pptx.ChartXml.series(chart);
            assertThat(series.get(1).xml().xmlText()).as("Präsentation übersteuert").contains("112233");
            assertThat(series.get(0).xml().xmlText()).as("zentral gilt weiter").contains("AAAAAA");
        }
    }

    @Test
    void unknownColorNameInPresentationColorsIsReported() {
        var c = example.config();
        var config = new PresentationConfig(c.name(), c.template(), c.output(), c.parameters(), c.bindings(), null,
                null, null, null, null, false, null,
                new com.pptupdater.core.config.ColorConfig(null, null, Map.of("NAV", "ci-lila"), null));
        assertThat(new com.pptupdater.core.config.ConfigValidator().validate(config, dataSources))
                .anyMatch(p -> p.startsWith("'colors':") && p.contains("ci-lila"));
    }

    @Test
    void encryptsOutputWithPasswordFromEnvironment() throws Exception {
        RunResult r = run(example.config().template(), null, false, new ProtectionConfig("REPORT_PW"));
        assertThat(Encryption.isEncrypted(r.output())).isTrue();
        assertThat(r.password(Map.of("REPORT_PW", "geheim-123")::get)).isEqualTo("geheim-123");
        Path plain = Encryption.decryptToTemp(r.output(), "geheim-123");
        try (InputStream in = Files.newInputStream(plain); XMLSlideShow show = new XMLSlideShow(in)) {
            assertThat(ShapeIndex.of(show).find("tbl_kennzahlen")).isNotEmpty();
        } finally {
            Files.deleteIfExists(plain);
        }
        assertThatThrownBy(() -> Encryption.decryptToTemp(r.output(), "falsch")).hasMessageContaining("falsch");
    }

    @Test
    void missingPasswordStopsTheRun() {
        assertThatThrownBy(() -> run(example.config().template(), null, false, new ProtectionConfig("FEHLT")))
                .isInstanceOf(RunException.class).hasMessageContaining("FEHLT");
    }

    @Test
    void acceptsPotxTemplatesAndWritesAPresentation() throws Exception {
        Path potx = out.resolve("vorlage.potx");
        Files.copy(example.templatePath(), potx);
        try (OPCPackage pkg = OPCPackage.open(potx.toFile())) {
            pkg.replaceContentType(PptUpdater.PPTX_CONTENT_TYPE, PptUpdater.POTX_CONTENT_TYPE);
        }
        RunResult r = run(potx.toString(), null, false, null);
        try (OPCPackage pkg = OPCPackage.open(r.output().toFile())) {
            assertThat(pkg.getPartsByContentType(PptUpdater.PPTX_CONTENT_TYPE)).hasSize(1);
            assertThat(pkg.getPartsByContentType(PptUpdater.POTX_CONTENT_TYPE)).isEmpty();
        }
    }

    // --- SmartArt --------------------------------------------------------------------------------

    private static final String DATA = """
            <dgm:dataModel xmlns:dgm="http://schemas.openxmlformats.org/drawingml/2006/diagram" \
            xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
            <dgm:ptLst><dgm:pt modelId="{00000000-0000-0000-0000-000000000001}" type="doc"><dgm:prSet/><dgm:spPr/>\
            <dgm:t><a:bodyPr/><a:p><a:r><a:t>Fonds {fonds}</a:t></a:r></a:p></dgm:t></dgm:pt></dgm:ptLst>
            <dgm:cxnLst/><dgm:bg/><dgm:whole/>
            <dgm:extLst><a:ext uri="http://schemas.microsoft.com/office/drawing/2008/diagram">\
            <dsp:dataModelExt xmlns:dsp="http://schemas.microsoft.com/office/drawing/2008/diagram" relId="rIdD" \
            minVer="http://schemas.openxmlformats.org/drawingml/2006/diagram"/></a:ext></dgm:extLst>
            </dgm:dataModel>""";

    private static final String DRAWING = """
            <dsp:drawing xmlns:dsp="http://schemas.microsoft.com/office/drawing/2008/diagram" \
            xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"><dsp:spTree><dsp:nvGrpSpPr>\
            <dsp:cNvPr id="0" name=""/><dsp:cNvGrpSpPr/></dsp:nvGrpSpPr><dsp:grpSpPr/>\
            <dsp:sp modelId="{00000000-0000-0000-0000-000000000002}"><dsp:nvSpPr><dsp:cNvPr id="0" name=""/>\
            <dsp:cNvSpPr/></dsp:nvSpPr><dsp:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="100" cy="100"/></a:xfrm>\
            <a:prstGeom prst="rect"><a:avLst/></a:prstGeom></dsp:spPr><dsp:txBody><a:bodyPr/><a:p><a:r>\
            <a:t>Fonds {fonds}</a:t></a:r></a:p></dsp:txBody></dsp:sp></dsp:spTree></dsp:drawing>""";

    private static final String FRAME = """
            <p:graphicFrame xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" \
            xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" \
            xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">\
            <p:nvGraphicFramePr><p:cNvPr id="9" name="smart_fonds"/><p:cNvGraphicFramePr/><p:nvPr/>\
            </p:nvGraphicFramePr><p:xfrm><a:off x="0" y="0"/><a:ext cx="1000000" cy="1000000"/></p:xfrm>\
            <a:graphic><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/diagram">\
            <dgm:relIds xmlns:dgm="http://schemas.openxmlformats.org/drawingml/2006/diagram" r:dm="rIdM" \
            r:lo="rIdM" r:qs="rIdM" r:cs="rIdM"/></a:graphicData></a:graphic></p:graphicFrame>""";

    private static void part(OPCPackage pkg, org.apache.poi.openxml4j.opc.PackagePart slide, String name,
                             String contentType, String relType, String id, String xml) throws Exception {
        var partName = PackagingURIHelper.createPartName(name);
        var part = pkg.createPart(partName, contentType);
        try (OutputStream os = part.getOutputStream()) {
            os.write(xml.getBytes(StandardCharsets.UTF_8));
        }
        slide.addRelationship(partName, TargetMode.INTERNAL, relType, id);
    }

    @Test
    void replacesPlaceholdersInSmartArtDataAndDrawing() throws Exception {
        Path file = out.resolve("smartart.pptx");
        try (XMLSlideShow show = new XMLSlideShow()) {
            var slide = show.createSlide();
            var frame = org.apache.xmlbeans.XmlObject.Factory.parse(FRAME);
            try (XmlCursor src = frame.newCursor(); XmlCursor dst = slide.getXmlObject().getCSld().getSpTree()
                    .newCursor()) {
                src.toFirstChild();
                dst.toEndToken();
                src.copyXml(dst);
            }
            var pkg = show.getPackage();
            part(pkg, slide.getPackagePart(), "/ppt/diagrams/data1.xml",
                    "application/vnd.openxmlformats-officedocument.drawingml.diagramData+xml",
                    "http://schemas.openxmlformats.org/officeDocument/2006/relationships/diagramData", "rIdM", DATA);
            part(pkg, slide.getPackagePart(), "/ppt/diagrams/drawing1.xml",
                    "application/vnd.ms-office.drawingml.diagramDrawing+xml",
                    "http://schemas.microsoft.com/office/2007/relationships/diagramDrawing", "rIdD", DRAWING);
            Files.write(file, TestDecks.bytes(show));
        }
        try (InputStream in = Files.newInputStream(file); XMLSlideShow show = new XMLSlideShow(in)) {
            var targets = ShapeIndex.of(show).find("smart_fonds");
            assertThat(targets).singleElement().satisfies(t -> assertThat(t.kind()).isEqualTo("SmartArt"));
            BindingReport report = new BindingReport();
            new TextBinder().apply(targets, new BindingConfig("smart_fonds", BindingType.TEXT, null, null, null, null,
                    null, false), new BindingData(Map.of("fonds", "Global Equity"), null), new ValueFormatter(), report);
            assertThat(report.infos()).contains("2 Platzhalter ersetzt");
            Files.write(file, TestDecks.bytes(show));
        }
        try (OPCPackage pkg = OPCPackage.open(file.toFile())) {
            for (String name : List.of("/ppt/diagrams/data1.xml", "/ppt/diagrams/drawing1.xml")) {
                try (InputStream in = pkg.getPart(PackagingURIHelper.createPartName(name)).getInputStream()) {
                    assertThat(new String(in.readAllBytes(), StandardCharsets.UTF_8)).contains("Fonds Global Equity")
                            .doesNotContain("{fonds}");
                }
            }
        }
    }
}
