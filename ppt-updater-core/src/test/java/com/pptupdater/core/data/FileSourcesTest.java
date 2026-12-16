package com.pptupdater.core.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pptupdater.core.config.DataSourceConfig;
import com.pptupdater.core.config.FileSource;
import com.pptupdater.core.config.SourceType;
import com.pptupdater.core.secret.PasswordResolver;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.util.AreaReference;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFTable;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Excel- und CSV-Dateien als Datenquellen, abgefragt mit SQL über H2 im Speicher. */
class FileSourcesTest {

    @TempDir
    Path dir;

    private static DataSourceConnector connector(DataSourceConfig ds) {
        return Connectors.create(ds, PasswordResolver.environmentOnly(name -> null));
    }

    /** Arbeitsmappe mit Blatt „Kennzahlen 2026“ und Excel-Tabelle „Ziele“ (mit Summenzeile) auf Blatt „Planung“. */
    private Path workbook() throws Exception {
        Path file = dir.resolve("planung.xlsx");
        try (XSSFWorkbook wb = new XSSFWorkbook(); OutputStream out = Files.newOutputStream(file)) {
            XSSFCellStyle date = wb.createCellStyle();
            date.setDataFormat(wb.getCreationHelper().createDataFormat().getFormat("dd.mm.yyyy"));
            XSSFSheet kpi = wb.createSheet("Kennzahlen 2026");
            kpi.createRow(1).createCell(1).setCellValue("Fonds");   // Tabelle beginnt bei B2
            kpi.getRow(1).createCell(2).setCellValue("Rendite");
            kpi.getRow(1).createCell(3).setCellValue("Stichtag");
            kpi.getRow(1).createCell(4).setCellValue("Doppelt");
            Object[][] data = {{"F001", 0.0525}, {"F002", -0.01}};
            for (int i = 0; i < data.length; i++) {
                XSSFRow row = kpi.createRow(i + 2);
                row.createCell(1).setCellValue((String) data[i][0]);
                row.createCell(2).setCellValue((Double) data[i][1]);
                row.createCell(3).setCellValue(LocalDate.of(2026, 12, 31));
                row.getCell(3).setCellStyle(date);
                row.createCell(4).setCellFormula("C" + (i + 3) + "*2");
            }
            kpi.createRow(5); // leere Zeile wird übersprungen
            kpi.createRow(6).createCell(1).setCellValue("F003");

            XSSFSheet plan = wb.createSheet("Planung");
            String[][] rows = {{"Fonds", "Ziel"}, {"F001", "5"}, {"F002", "4"}, {"Summe", "9"}};
            for (int r = 0; r < rows.length; r++) {
                XSSFRow row = plan.createRow(r);
                row.createCell(0).setCellValue(rows[r][0]);
                if (r == 0) {
                    row.createCell(1).setCellValue(rows[r][1]);
                } else {
                    row.createCell(1).setCellValue(Double.parseDouble(rows[r][1]));
                }
            }
            XSSFTable table = plan.createTable(new AreaReference(new CellReference(0, 0), new CellReference(3, 1),
                    wb.getSpreadsheetVersion()));
            table.setName("Ziele");
            table.setDisplayName("Ziele");
            table.getCTTable().setTotalsRowCount(1);
            wb.setForceFormulaRecalculation(false);
            // zwischengespeicherte Formelergebnisse schreiben, wie Excel es beim Speichern tut
            wb.getCreationHelper().createFormulaEvaluator().evaluateAll();
            wb.write(out);
        }
        return file;
    }

    @Test
    void excelSheetsAndTablesWithParameters() throws Exception {
        Path file = workbook();
        DataSourceConfig ds = DataSourceConfig.file("planung", null, SourceType.EXCEL, FileSource.of("planung.xlsx"))
                .resolvedAgainst(dir);
        assertThat(ds.file().path()).isEqualTo(file.toString());
        try (DataSourceConnector c = connector(ds)) {
            assertThat(c.tables(10)).extracting(TableInfo::name)
                    .containsExactly("KENNZAHLEN_2026", "PLANUNG", "ZIELE");
            QueryResult r = c.query("SELECT fonds, rendite, stichtag, doppelt FROM kennzahlen_2026 WHERE fonds = :f",
                    Map.of("f", "F002"));
            assertThat(r.rows()).singleElement().satisfies(row -> {
                assertThat((BigDecimal) row.get(1)).isEqualByComparingTo("-0.01");
                assertThat(row.get(2)).isEqualTo(LocalDate.of(2026, 12, 31));
                assertThat((BigDecimal) row.get(3)).isEqualByComparingTo("-0.02");
            });
            assertThat(c.query("SELECT COUNT(*) FROM kennzahlen_2026", Map.of()).rows()).containsExactly(List.of(3L));
            // Summenzeile der Excel-Tabelle gehört nicht zu den Daten
            assertThat(c.query("SELECT fonds, ziel FROM ziele ORDER BY fonds", Map.of()).rows())
                    .containsExactly(List.of("F001", 5L), List.of("F002", 4L));
            assertThat(c.testConnection()).isEqualTo("Excel-Datei: 3 Tabelle(n)");
        }
    }

    @Test
    void excelNamedRanges() throws Exception {
        Path file = dir.resolve("modell.xlsx");
        try (XSSFWorkbook wb = new XSSFWorkbook(); OutputStream out = Files.newOutputStream(file)) {
            XSSFSheet model = wb.createSheet("Modell");
            model.createRow(0).createCell(0).setCellValue("Überschrift über dem Bereich");
            String[][] rows = {{"Szenario", "Ergebnis"}, {"Basis", "1.5"}, {"Stress", "-2"}};
            for (int r = 0; r < rows.length; r++) {
                XSSFRow row = model.createRow(r + 2);
                row.createCell(1).setCellValue(rows[r][0]);
                if (r == 0) {
                    row.createCell(2).setCellValue(rows[r][1]);
                } else {
                    row.createCell(2).setCellValue(Double.parseDouble(rows[r][1]));
                }
            }
            XSSFCellStyle date = wb.createCellStyle();
            date.setDataFormat(wb.getCreationHelper().createDataFormat().getFormat("dd.mm.yyyy"));
            model.createRow(7).createCell(1).setCellValue(LocalDate.of(2026, 12, 31));
            model.getRow(7).getCell(1).setCellStyle(date);
            XSSFSheet columns = wb.createSheet("Spalten");
            columns.createRow(0).createCell(0).setCellValue("Fonds");
            columns.createRow(1).createCell(0).setCellValue("F001");
            columns.createRow(2).createCell(0).setCellValue("F002");
            name(wb, "Szenarien", "Modell!$B$3:$C$5", -1);
            name(wb, "Stichtag", "Modell!$B$8", -1);
            name(wb, "Fondsliste", "Spalten!$A:$A", -1);
            name(wb, "Zeilen", "Spalten!$1:$2", -1);
            name(wb, "Modell", "Modell!$B$3:$C$4", -1);            // gleichnamiges Blatt: Bereich hat Vorrang
            name(wb, "Dynamisch", "OFFSET(Modell!$B$3,0,0,3,2)", -1);  // keine feste Adresse: übersprungen
            name(wb, "Konstante", "0.25", -1);
            name(wb, "Kaputt", "#REF!", -1);
            name(wb, "NurBlatt", "Modell!$B$3:$C$5", 0);             // gilt nur für ein Blatt
            wb.write(out);
        }
        DataSourceConfig ds = DataSourceConfig.file("modell", null, SourceType.EXCEL, FileSource.of("modell.xlsx"))
                .resolvedAgainst(dir);
        try (DataSourceConnector c = connector(ds)) {
            assertThat(c.tables(20)).extracting(TableInfo::name)
                    .containsExactlyInAnyOrder("SPALTEN", "SZENARIEN", "STICHTAG", "FONDSLISTE", "ZEILEN", "MODELL");
            assertThat(c.query("SELECT fonds FROM zeilen", Map.of()).rows()).containsExactly(List.of("F001"));
            assertThat(c.query("SELECT szenario, ergebnis FROM szenarien ORDER BY ergebnis", Map.of()).rows())
                    .extracting(row -> row.get(0)).containsExactly("Stress", "Basis");
            assertThat(c.query("SELECT value FROM stichtag", Map.of()).rows())
                    .containsExactly(List.of(LocalDate.of(2026, 12, 31)));
            assertThat(c.query("SELECT fonds FROM fondsliste ORDER BY fonds", Map.of()).rows())
                    .containsExactly(List.of("F001"), List.of("F002"));
            assertThat(c.query("SELECT szenario FROM modell", Map.of()).rows()).containsExactly(List.of("Basis"));
        }
    }

    private static void name(XSSFWorkbook wb, String name, String formula, int sheet) {
        var n = wb.createName();
        n.setNameName(name);
        if (sheet >= 0) {
            n.setSheetIndex(sheet);
        }
        n.setRefersToFormula(formula);
    }

    @Test
    void missingOrBrokenExcelFileIsReported() throws Exception {
        DataSourceConfig missing = DataSourceConfig.file("x", null, SourceType.EXCEL,
                FileSource.of(dir.resolve("fehlt.xlsx").toString()));
        try (DataSourceConnector c = connector(missing)) {
            assertThatThrownBy(c::testConnection).hasMessageStartingWith("Datei nicht gefunden: ");
        }
        Files.writeString(dir.resolve("kaputt.xlsx"), "kein Excel");
        DataSourceConfig broken = DataSourceConfig.file("x", null, SourceType.EXCEL,
                FileSource.of(dir.resolve("kaputt.xlsx").toString()));
        try (DataSourceConnector c = connector(broken)) {
            assertThatThrownBy(c::testConnection).hasMessageStartingWith("Excel-Datei nicht lesbar: ");
        }
    }

    @Test
    void germanCsvFromExcel() throws Exception {
        Path file = dir.resolve("Export Fonds.csv");
        Files.write(file, "Fonds;Volumen;Stichtag;Kommentar\r\nF001;1.234,50;31.12.2026;\"mit ; und \"\"Zitat\"\"\"\r\nF002;-7;01.01.2027;Größe\r\n\r\n"
                .getBytes(Charset.forName("windows-1252")));
        DataSourceConfig ds = DataSourceConfig.file("export", null, SourceType.CSV, FileSource.of(file.toString()));
        try (DataSourceConnector c = connector(ds)) {
            QueryResult r = c.query("SELECT * FROM export_fonds ORDER BY fonds", Map.of());
            assertThat(r.columns()).containsExactly("FONDS", "VOLUMEN", "STICHTAG", "KOMMENTAR");
            assertThat((BigDecimal) r.rows().get(0).get(1)).isEqualByComparingTo("1234.5");
            assertThat(r.rows().get(0).get(2)).isEqualTo(LocalDate.of(2026, 12, 31));
            assertThat(r.rows().get(0).get(3)).isEqualTo("mit ; und \"Zitat\"");
            assertThat(r.rows().get(1).get(3)).as("windows-1252 erkannt").isEqualTo("Größe");
        }
    }

    @Test
    void englishCsvWithOptions() throws Exception {
        Path file = dir.resolve("data.txt");
        Files.writeString(file, "﻿fund|amount|as_of\nF001|1,234.5|2026-12-31\nF002|\"7\"|\n",
                StandardCharsets.UTF_8);
        DataSourceConfig ds = DataSourceConfig.file("x", null, SourceType.CSV,
                new FileSource(file.toString(), "|", "UTF-8", false, "werte"));
        try (DataSourceConnector c = connector(ds)) {
            QueryResult r = c.query("SELECT fund, amount, as_of FROM werte ORDER BY fund", Map.of());
            assertThat((BigDecimal) r.rows().get(0).get(1)).isEqualByComparingTo("1234.5");
            assertThat(r.rows().get(0).get(2)).isEqualTo(LocalDate.of(2026, 12, 31));
            assertThat(r.rows().get(1)).containsExactly("F002", new BigDecimal("7"), null);
        }
    }

    @Test
    void csvParsingDetails() throws Exception {
        assertThat(CsvLoader.delimiter(null, "a,b,c\n1;2")).isEqualTo(',');
        assertThat(CsvLoader.delimiter(null, "a\tb")).isEqualTo('\t');
        assertThat(CsvLoader.delimiter("\\t", "")).isEqualTo('\t');
        assertThat(CsvLoader.parse("a;\"b\nc\";d\ne", ';'))
                .containsExactly(List.of("a", "b\nc", "d"), List.of("e"));
        assertThatThrownBy(() -> CsvLoader.parse("a;\"b", ';')).hasMessageContaining("nicht geschlossen");
        assertThat(CsvLoader.value("1.234", true)).isEqualTo(new BigDecimal("1234"));
        assertThat(CsvLoader.value("1.5", true)).isEqualTo("1.5");
        assertThat(CsvLoader.value("1,5", false)).isEqualTo("1,5");
        assertThat(CsvLoader.value("007", true)).isEqualTo(7L);
        assertThat(CsvLoader.value("31.02.2026", true)).isEqualTo("31.02.2026");
        assertThat(CsvLoader.value(" ", true)).isNull();
        assertThat(CsvLoader.decode("Größe".getBytes(StandardCharsets.UTF_8), null)).isEqualTo("Größe");
    }

    @Test
    void csvWithTooManyValuesIsReported() throws Exception {
        Path file = dir.resolve("x.csv");
        Files.writeString(file, "a;b\n1;2;3\n");
        try (DataSourceConnector c = connector(DataSourceConfig.file("x", null, SourceType.CSV,
                FileSource.of(file.toString())))) {
            assertThatThrownBy(c::testConnection).hasMessage("CSV-Datei x.csv, Zeile 2: 3 Werte, erwartet 2");
        }
        assertThat(Arrays.asList(CsvLoader.baseName(Path.of("a.b.csv")), CsvLoader.baseName(Path.of("ohne"))))
                .containsExactly("a.b", "ohne");
    }
}
