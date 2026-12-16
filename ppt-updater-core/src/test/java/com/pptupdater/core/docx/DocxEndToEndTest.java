package com.pptupdater.core.docx;

import static org.assertj.core.api.Assertions.assertThat;

import com.pptupdater.core.PptUpdater;
import com.pptupdater.core.config.ConfigLoader;
import com.pptupdater.core.config.DataSourceConfig;
import com.pptupdater.core.config.DataSourcesConfig;
import com.pptupdater.core.config.LoadedPresentation;
import com.pptupdater.core.data.DataSources;
import com.pptupdater.core.run.BindingResult;
import com.pptupdater.core.run.BindingStatus;
import com.pptupdater.core.run.RunRequest;
import com.pptupdater.core.run.RunResult;
import com.pptupdater.core.testsupport.ExampleDocxTemplate;
import com.pptupdater.core.testsupport.ExampleLibrary;
import com.pptupdater.core.testsupport.OoxmlSchema;
import java.io.InputStream;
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
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Fills the Word template of the demo ({@code examples/factsheet.json}) from the example database. */
class DocxEndToEndTest {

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
            st.execute("RUNSCRIPT FROM '" + EXAMPLES.resolve("sample-database.sql").toAbsolutePath().toString()
                    .replace('\\', '/') + "'");
        }
        dataSources = new DataSourcesConfig(List.of(
                new DataSourceConfig("funddata", null, url, null, null, null),
                new DataSourceConfig("risk", null, url, null, null, null)))
                .withLibrary(ExampleLibrary.of());
        example = new ConfigLoader().loadPresentation(EXAMPLES.resolve("factsheet.json"));
    }

    @AfterEach
    void tearDown() throws Exception {
        db.close();
    }

    private Object scalar(String sql) throws Exception {
        try (var st = db.createStatement(); var rs = st.executeQuery(sql)) {
            rs.next();
            return rs.getObject(1);
        }
    }

    private static XWPFTable table(XWPFDocument doc, String caption) {
        return doc.getTables().stream().filter(t -> t.getCTTbl().getTblPr().getTblCaption() != null
                && caption.equals(t.getCTTbl().getTblPr().getTblCaption().getVal())).findFirst().orElseThrow();
    }

    @Test
    void fillsWordTemplateEndToEnd() throws Exception {
        RunResult r = updater.run(new RunRequest(example, dataSources, PARAMS, out));

        assertThat(r.output()).isEqualTo(out.resolve("Factsheet_F001_2026-10-31.docx"));
        assertThat(r.report().bindings()).filteredOn(b -> b.status() == BindingStatus.ERROR)
                .extracting(BindingResult::shape, BindingResult::messages).isEmpty();
        assertThat(OoxmlSchema.violations(r.output())).as("Word muss die Datei ohne Reparatur öffnen").isEmpty();

        String fundName = (String) scalar("SELECT fund_name FROM fund WHERE fund_id = 'F001'");
        int positions = ((Number) scalar("SELECT COUNT(*) FROM fund_position WHERE fund_id = 'F001'"
                + " AND as_of = DATE '2026-10-31'")).intValue();
        int kpis = ((Number) scalar("SELECT COUNT(*) FROM fund_kpi WHERE fund_id = 'F001'"
                + " AND as_of = DATE '2026-10-31'")).intValue();

        try (InputStream in = Files.newInputStream(r.output()); var doc = new XWPFDocument(in);
             var extractor = new XWPFWordExtractor(doc)) {
            String text = extractor.getText();
            assertThat(text).contains("Factsheet " + fundName, "Fund F001 · as of October 31, 2026 · fund currency EUR",
                    "Performance in the reporting month: ", fundName + " · Factsheet as of Oct 31, 2026")
                    .doesNotContain("{");

            XWPFTable kennzahlen = table(doc, "tbl_key_figures");
            assertThat(kennzahlen.getNumberOfRows()).isEqualTo(1 + kpis);
            assertThat(kennzahlen.getRow(1).getCell(0).getText()).isEqualTo("Performance");
            assertThat(kennzahlen.getRow(1).getCell(1).getText()).endsWith("%");

            XWPFTable positionen = table(doc, "tbl_positions");
            assertThat(positionen.getNumberOfRows()).isEqualTo(2 + positions);
            assertThat(positionen.getRow(1 + positions).getCell(0).getText())
                    .isEqualTo("Total (" + positions + " positions)");
            assertThat(positionen.getRow(1 + positions).getCell(2).getText()).endsWith("%");

            assertThat(doc.getCharts()).hasSize(2).allSatisfy(chart ->
                    assertThat(com.pptupdater.core.pptx.ChartXml.series(chart).getFirst().val().getNumRef().getNumCache().getPtCount().getVal()).isGreaterThan(3));
            assertThat(doc.getAllPictures()).hasSizeGreaterThan(1);
            assertThat(doc.getProperties().getCoreProperties().getTitle()).isEqualTo("Factsheet F001 as of Oct 31, 2026");
        }
    }

    @Test
    void committedTemplateMatchesGenerator() throws Exception {
        try (var generated = ExampleDocxTemplate.create();
             InputStream in = Files.newInputStream(EXAMPLES.resolve("Factsheet_Template.docx"));
             var committed = new XWPFDocument(in)) {
            assertThat(DocxIndex.of(committed).names()).as("./gradlew :ppt-updater-core:exampleDocxTemplate")
                    .containsExactlyElementsOf(DocxIndex.of(generated).names())
                    .contains("ctl_comment", "bm_currency", "tbl_key_figures", "tbl_positions", "chart_performance",
                            "chart_risk", "img_logo", DocxIndex.DOCUMENT);
            // POI keeps XWPF elements cached: read the generated document again so content controls count
            var bytes = new java.io.ByteArrayOutputStream();
            generated.write(bytes);
            try (var reread = new XWPFDocument(new java.io.ByteArrayInputStream(bytes.toByteArray()));
                 var committedText = new org.apache.poi.xwpf.extractor.XWPFWordExtractor(committed);
                 var generatedText = new org.apache.poi.xwpf.extractor.XWPFWordExtractor(reread)) {
                assertThat(committedText.getText()).as("texts: ./gradlew :ppt-updater-core:exampleDocxTemplate")
                        .isEqualTo(generatedText.getText());
            }
            assertThat(OoxmlSchema.violations(committed)).isEmpty();
        }
    }
}
