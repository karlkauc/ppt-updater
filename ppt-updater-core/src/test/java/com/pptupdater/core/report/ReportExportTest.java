package com.pptupdater.core.report;

import static org.assertj.core.api.Assertions.assertThat;

import com.pptupdater.core.PptUpdater;
import com.pptupdater.core.config.BindingType;
import com.pptupdater.core.config.ConfigLoader;
import com.pptupdater.core.run.BindingResult;
import com.pptupdater.core.run.BindingStatus;
import com.pptupdater.core.run.RunReport;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ReportExportTest {

    @TempDir
    Path dir;

    static RunReport report(String presentation, Instant started) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("asOfDate", "31.10.2026");
        params.put("fundId", "F001");
        return new RunReport(presentation, "monthly-report.json", "MonthlyReport_Template.pptx", "abc123",
                "MonthlyReport_F001_2026-10-31.pptx", params, started, 1234, BindingStatus.ERROR, List.of(
                new BindingResult("txt_as_of_date", BindingType.TEXT, BindingStatus.OK, List.of(1), null, null,
                        null, 3, List.of("1 Platzhalter ersetzt")),
                new BindingResult("tbl_key_figures", BindingType.TABLE, BindingStatus.WARNING, List.of(2),
                        "funddata", "SELECT label FROM fund_kpi", 4, 25,
                        List.of("Vorlage hat 2 Datenzeile(n), Abfrage lieferte 4", "4 Zeilen geschrieben")),
                new BindingResult("txt_fehlt", BindingType.TEXT, BindingStatus.ERROR, List.of(), null, null,
                        null, 0, List.of("Shape 'txt_fehlt' nicht in der Vorlage gefunden"))), "0.1.0");
    }

    private static Path write(Path file, RunReport report) throws Exception {
        new ConfigLoader().mapper().writeValue(file.toFile(), report);
        return file;
    }

    @Test
    void readsSavedReportBackIncludingEmptyLists() throws Exception {
        RunReport original = report("Fund Monthly Report", Instant.parse("2026-11-18T07:30:00Z"));
        Path file = write(dir.resolve("a" + PptUpdater.REPORT_SUFFIX), original);
        assertThat(Files.readString(file)).doesNotContain("\"slides\" : [ ]");

        assertThat(RunReports.read(file)).isEqualTo(original);
    }

    @Test
    void readsReportsOfNewerVersionsWithUnknownFields() throws Exception {
        Path file = write(dir.resolve("neu" + PptUpdater.REPORT_SUFFIX),
                report("Fund Monthly Report", Instant.parse("2026-11-18T07:30:00Z")));
        Files.writeString(file, Files.readString(file).replaceFirst("\\{", "{ \"kuenftigesFeld\" : 1,"));

        assertThat(RunReports.read(file).presentation()).isEqualTo("Fund Monthly Report");
        assertThat(RunReports.list(dir, null)).hasSize(1);
    }

    @Test
    void listsReportsNewestFirstAndFiltersByPresentation() throws Exception {
        write(dir.resolve("alt" + PptUpdater.REPORT_SUFFIX), report("A", Instant.parse("2026-10-01T08:00:00Z")));
        write(dir.resolve("neu" + PptUpdater.REPORT_SUFFIX), report("A", Instant.parse("2026-11-01T08:00:00Z")));
        write(dir.resolve("andere" + PptUpdater.REPORT_SUFFIX), report("B", Instant.parse("2026-11-02T08:00:00Z")));
        Files.writeString(dir.resolve("kaputt" + PptUpdater.REPORT_SUFFIX), "{");
        Files.writeString(dir.resolve("notiz.json"), "{}");

        assertThat(RunReports.list(dir, "A")).extracting(s -> s.file().getFileName().toString())
                .containsExactly("neu.report.json", "alt.report.json");
        assertThat(RunReports.list(dir, null)).hasSize(3);
        assertThat(RunReports.list(dir.resolve("gibt-es-nicht"), null)).isEmpty();
    }

    @Test
    void listsReportsWithTheFormerGermanSuffixToo() throws Exception {
        write(dir.resolve("alt" + PptUpdater.LEGACY_REPORT_SUFFIX), report("A", Instant.parse("2026-10-01T08:00:00Z")));
        write(dir.resolve("neu" + PptUpdater.REPORT_SUFFIX), report("A", Instant.parse("2026-11-01T08:00:00Z")));

        assertThat(RunReports.list(dir, "A")).extracting(s -> s.file().getFileName().toString())
                .containsExactly("neu.report.json", "alt.protokoll.json");
    }

    @Test
    void exportsExcelWithHeaderAndOneRowPerBinding() throws Exception {
        RunReport report = report("Fund Monthly Report", Instant.parse("2026-11-18T07:30:00Z"));
        Path xlsx = ExcelReportExporter.defaultTarget(dir.resolve("Monatsreport.report.json"));
        assertThat(xlsx.getFileName().toString()).isEqualTo("Monatsreport.report.xlsx");

        new ExcelReportExporter(ZoneId.of("Europe/Vienna")).export(report, xlsx);

        try (InputStream in = Files.newInputStream(xlsx); var wb = new XSSFWorkbook(in)) {
            var sheet = wb.getSheet("Protokoll");
            assertThat(text(sheet.getRow(0), 0)).isEqualTo("Protokoll: Fund Monthly Report");
            Map<String, String> info = new LinkedHashMap<>();
            int r = 2;
            for (; sheet.getRow(r) != null; r++) {
                info.put(text(sheet.getRow(r), 0), text(sheet.getRow(r), 1));
            }
            assertThat(info).containsEntry("Gesamtstatus", "Fehler")
                    .containsEntry("Start", "18.11.2026 08:30:00")
                    .containsEntry("Parameter asOfDate", "31.10.2026")
                    .containsEntry("Parameter fundId", "F001")
                    .containsEntry("Prüfsumme Vorlage (SHA-256)", "abc123")
                    .containsEntry("Bindings", "1 OK, 1 Warnung, 1 Fehler, 0 übersprungen");

            int header = r + 1;
            assertThat(text(sheet.getRow(header), 0)).isEqualTo("Status");
            Row table = sheet.getRow(header + 2);
            assertThat(text(table, 0)).isEqualTo("Warnung");
            assertThat(text(table, 1)).isEqualTo("tbl_key_figures");
            assertThat(text(table, 2)).isEqualTo("Tabelle");
            assertThat(table.getCell(5).getNumericCellValue()).isEqualTo(4);
            assertThat(text(table, 7)).isEqualTo("Vorlage hat 2 Datenzeile(n), Abfrage lieferte 4\n4 Zeilen geschrieben");
            assertThat(text(table, 8)).isEqualTo("SELECT label FROM fund_kpi");
            assertThat(sheet.getRow(header + 3).getCell(3).getStringCellValue()).isEmpty();
            assertThat(sheet.getPaneInformation().isFreezePane()).isTrue();
        }
        try (var files = Files.list(dir)) {
            assertThat(files).as("keine temporären Dateien").hasSize(1);
        }
    }

    private static String text(Row row, int c) {
        return row.getCell(c).getStringCellValue();
    }
}
