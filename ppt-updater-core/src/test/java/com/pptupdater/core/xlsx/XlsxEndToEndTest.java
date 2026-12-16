package com.pptupdater.core.xlsx;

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
import com.pptupdater.core.testsupport.ExampleLibrary;
import com.pptupdater.core.testsupport.ExampleXlsxTemplate;
import com.pptupdater.core.testsupport.OoxmlSchema;
import java.io.InputStream;
import java.math.BigDecimal;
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
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.xmlbeans.XmlObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Excel-Vorlage der Demo ({@code examples/risk-report.json}) mit der Beispieldatenbank befüllen. */
class XlsxEndToEndTest {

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
        example = new ConfigLoader().loadPresentation(EXAMPLES.resolve("risk-report.json"));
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

    @Test
    void fillsExcelTemplateEndToEnd() throws Exception {
        RunResult r = updater.run(new RunRequest(example, dataSources, PARAMS, out));

        assertThat(r.output()).isEqualTo(out.resolve("RiskReport_F001_2026-10-31.xlsx"));
        assertThat(r.reportFile()).isEqualTo(out.resolve("RiskReport_F001_2026-10-31.report.json"));
        assertThat(r.report().bindings()).filteredOn(b -> b.status() == BindingStatus.ERROR)
                .extracting(BindingResult::shape, BindingResult::messages).isEmpty();
        assertThat(OoxmlSchema.violations(r.output())).as("Excel muss die Datei ohne Reparatur öffnen").isEmpty();

        int positions = ((Number) scalar("SELECT COUNT(*) FROM fund_position WHERE fund_id = 'F001'"
                + " AND as_of = DATE '2026-10-31'")).intValue();
        int kpis = ((Number) scalar("SELECT COUNT(*) FROM fund_kpi WHERE fund_id = 'F001'"
                + " AND as_of = DATE '2026-10-31'")).intValue();
        BigDecimal volatility = (BigDecimal) scalar("SELECT value_ytd FROM fund_kpi WHERE fund_id = 'F001'"
                + " AND as_of = DATE '2026-10-31' AND label = 'Volatility'");
        String fundName = (String) scalar("SELECT fund_name FROM fund WHERE fund_id = 'F001'");
        assertThat(positions).isGreaterThan(2);
        assertThat(kpis).isGreaterThan(2);

        try (InputStream in = Files.newInputStream(r.output()); var wb = new XSSFWorkbook(in)) {
            XSSFSheet report = wb.getSheet("Report");
            // Text auf dem ganzen Blatt, auch in der Fußzeile
            assertThat(report.getRow(0).getCell(0).getStringCellValue()).isEqualTo("Risk report " + fundName);
            assertThat(report.getRow(1).getCell(0).getStringCellValue()).isEqualTo("Fund F001 · as of Oct 31, 2026");
            assertThat(report.getOddFooter().getCenter()).isEqualTo(fundName + " · as of Oct 31, 2026");
            // benannte Einzelzelle: Zahl, nicht Text
            assertThat(report.getRow(3).getCell(1).getNumericCellValue()).isEqualTo(volatility.doubleValue());

            // Excel-Tabelle wächst, die Formel darunter wächst mit und rutscht nach unten
            var table = report.getTables().getFirst();
            assertThat(table.getName()).isEqualTo("tbl_key_figures");
            assertThat(table.getEndCellReference().getRow()).isEqualTo(5 + kpis);
            assertThat(report.getRow(6).getCell(1).getCellType().name()).isEqualTo("NUMERIC");
            int formulaRow = 9 + kpis - 2;
            assertThat(report.getRow(formulaRow).getCell(1).getCellFormula()).isEqualTo("COUNTA(A7:A" + (6 + kpis) + ")");

            // benannter Bereich mit Summenzeile: Formeln umfassen alle Positionen
            XSSFSheet sheet = wb.getSheet("Positions");
            int footer = 1 + positions;
            assertThat(sheet.getRow(footer).getCell(3).getCellFormula()).isEqualTo("SUM(D2:D" + (1 + positions) + ")");
            assertThat(sheet.getRow(footer).getCell(0).getStringCellValue())
                    .isEqualTo("Total (" + positions + " positions)");
            assertThat(wb.getName("positions").getRefersToFormula())
                    .isEqualTo("Positions!$A$1:$E$" + (footer + 1));
            assertThat(sheet.getRow(1).getCell(3).getNumericCellValue()).isGreaterThan(0);

            // Charts verweisen auf die neuen Daten
            List<String> refs = new ArrayList<>();
            for (var chart : report.getDrawingPatriarch().getCharts()) {
                for (XmlObject f : chart.getCTChartSpace().selectPath(
                        "declare namespace c='http://schemas.openxmlformats.org/drawingml/2006/chart' .//c:val//c:f")) {
                    refs.add(f.newCursor().getTextValue());
                }
            }
            int days = ((Number) scalar("SELECT COUNT(*) FROM fund_performance p JOIN fund_period_return r"
                    + " ON r.fund_id = p.fund_id AND r.as_of = DATE '2026-10-31' AND r.share_class = 'A'"
                    + " WHERE p.fund_id = 'F001' AND p.nav_date >= r.from_1y AND p.nav_date <= DATE '2026-10-31'"))
                    .intValue();
            assertThat(refs).contains("Data!$B$2:$B$" + (days + 1), "Data!$C$2:$C$" + (days + 1));
            assertThat(wb.getSheet("Data").getRow(days).getCell(1)).isNotNull();

            // Logo ersetzt (PNG-Vorschau des SVG)
            var picture = report.getDrawingPatriarch().getShapes().stream()
                    .filter(s -> "img_logo".equals(s.getShapeName())).findFirst().orElseThrow();
            assertThat(((org.apache.poi.xssf.usermodel.XSSFPicture) picture).getPictureData().getData())
                    .isNotEqualTo(ExampleXlsxTemplateBytes.logo());
            assertThat(wb.getForceFormulaRecalculation()).isTrue();
            assertThat(wb.getProperties().getCoreProperties().getTitle()).isEqualTo("Risk report F001 as of Oct 31, 2026");
        }
    }

    @Test
    void committedTemplateMatchesGenerator() throws Exception {
        try (var generated = ExampleXlsxTemplate.create();
             InputStream in = Files.newInputStream(EXAMPLES.resolve("RiskReport_Template.xlsx"));
             var committed = new XSSFWorkbook(in)) {
            assertThat(XlsxIndex.of(committed).names()).as("./gradlew :ppt-updater-core:exampleXlsxTemplate")
                    .containsExactlyElementsOf(XlsxIndex.of(generated).names());
            assertThat(cells(committed)).as("texts: ./gradlew :ppt-updater-core:exampleXlsxTemplate")
                    .containsExactlyElementsOf(cells(generated));
            assertThat(OoxmlSchema.violations(committed)).isEmpty();
        }
    }

    /** Sheet names and the content of every cell, in sheet/row/column order. */
    private static java.util.List<String> cells(XSSFWorkbook workbook) {
        var out = new java.util.ArrayList<String>();
        for (var sheet : workbook) {
            out.add("[" + sheet.getSheetName() + "]");
            for (var row : sheet) {
                for (var cell : row) {
                    out.add(cell.getAddress() + "=" + cell);
                }
            }
        }
        return out;
    }

    /** Logo der Vorlage, zum Vergleich. */
    private static final class ExampleXlsxTemplateBytes {
        static byte[] logo() throws Exception {
            try (var wb = ExampleXlsxTemplate.create()) {
                return wb.getAllPictures().getFirst().getData();
            }
        }
    }
}
