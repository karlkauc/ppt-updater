package com.pptupdater.core.xlsx;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pptupdater.core.binding.BindingData;
import com.pptupdater.core.binding.BindingException;
import com.pptupdater.core.binding.BindingReport;
import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.config.BindingType;
import com.pptupdater.core.data.QueryResult;
import com.pptupdater.core.format.ValueFormatter;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.SpreadsheetVersion;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.util.AreaReference;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

/** Excel-Binder einzeln: Tabellen wachsen und schrumpfen mit ihren Formeln, Fehler kommen vor jeder Änderung. */
class XlsxBindersTest {

    private final BindingReport report = new BindingReport();

    /** Blatt mit Excel-Tabelle {@code tbl} (Kopf + 2 Datenzeilen, A1:B3), Summe in B5 und benannter Zelle. */
    private static XSSFWorkbook workbook() {
        XSSFWorkbook wb = new XSSFWorkbook();
        XSSFSheet sheet = wb.createSheet("Daten");
        sheet.createRow(0).createCell(0).setCellValue("Name");
        sheet.getRow(0).createCell(1).setCellValue("Wert");
        for (int r = 1; r <= 2; r++) {
            sheet.createRow(r).createCell(0).setCellValue("x" + r);
            sheet.getRow(r).createCell(1).setCellValue(r);
        }
        sheet.createRow(4).createCell(0).setCellValue("Summe");
        sheet.getRow(4).createCell(1).setCellFormula("SUM(B2:B3)");
        var table = sheet.createTable(new AreaReference("A1:B3", SpreadsheetVersion.EXCEL2007));
        table.setName("tbl");
        table.setDisplayName("tbl");
        table.updateHeaders();
        sheet.createRow(6).createCell(0).setCellValue("Stand {asOfDate}");
        sheet.createRow(7).createCell(0).setCellValue("{wert}");
        var name = wb.createName();
        name.setNameName("einzel");
        name.setRefersToFormula("Daten!$D$1");
        return wb;
    }

    private static QueryResult rows(int n) {
        List<List<Object>> data = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            data.add(Arrays.asList("n" + i, new BigDecimal(i * 10)));
        }
        return new QueryResult(List.of("NAME", "WERT"), data);
    }

    private void table(XSSFWorkbook wb, QueryResult result) throws BindingException {
        XlsxIndex[] index = {XlsxIndex.of(wb)};
        new XlsxTableBinder(() -> index[0] = XlsxIndex.of(wb)).apply(index[0].find("tbl"),
                new BindingConfig("tbl", BindingType.TABLE, "db", "SELECT ...", null, null, null, false),
                new BindingData(Map.of(), result), new ValueFormatter(), report);
    }

    private static byte[] bytes(XSSFWorkbook wb) throws Exception {
        var out = new ByteArrayOutputStream();
        wb.write(out);
        return out.toByteArray();
    }

    @Test
    void tableGrowsAndFormulaBelowFollows() throws Exception {
        try (XSSFWorkbook wb = workbook()) {
            table(wb, rows(5));
            XSSFSheet sheet = wb.getSheet("Daten");
            assertThat(sheet.getTables().getFirst().getArea().formatAsString()).isEqualTo("A1:B6");
            assertThat(sheet.getRow(5).getCell(1).getNumericCellValue()).isEqualTo(50);
            assertThat(sheet.getRow(5).getCell(0).getStringCellValue()).isEqualTo("n5");
            assertThat(sheet.getRow(7).getCell(1).getCellFormula()).isEqualTo("SUM(B2:B6)");
            assertThat(sheet.getRow(7).getCell(0).getStringCellValue()).isEqualTo("Summe");
        }
    }

    @Test
    void tableShrinksAndFormulaFollows() throws Exception {
        try (XSSFWorkbook wb = workbook()) {
            table(wb, rows(1));
            XSSFSheet sheet = wb.getSheet("Daten");
            assertThat(sheet.getTables().getFirst().getArea().formatAsString()).isEqualTo("A1:B2");
            assertThat(sheet.getRow(3).getCell(1).getCellFormula()).isEqualTo("SUM(B2:B2)");
            assertThat(sheet.getRow(5).getCell(0).getStringCellValue()).isEqualTo("Stand {asOfDate}");
        }
    }

    @Test
    void emptyResultKeepsOneBlankRow() throws Exception {
        try (XSSFWorkbook wb = workbook()) {
            table(wb, rows(0));
            XSSFSheet sheet = wb.getSheet("Daten");
            assertThat(sheet.getTables().getFirst().getArea().formatAsString()).isEqualTo("A1:B2");
            assertThat(sheet.getRow(1).getCell(1).getCellType()).isEqualTo(CellType.BLANK);
            assertThat(report.warnings()).anyMatch(w -> w.contains("leere Datenzeile"));
        }
    }

    @Test
    void wrongTargetFailsBeforeAnyChange() throws Exception {
        try (XSSFWorkbook wb = workbook()) {
            byte[] before = bytes(wb);
            var index = XlsxIndex.of(wb);
            assertThatThrownBy(() -> new XlsxChartBinder().apply(index.find("tbl"),
                    new BindingConfig("tbl", BindingType.CHART, "db", "SELECT ...", null, null, null, false),
                    new BindingData(Map.of(), rows(2)), new ValueFormatter(), report))
                    .isInstanceOf(BindingException.class).hasMessageContaining("kein Chart");
            assertThat(bytes(wb)).hasSameSizeAs(before);
            assertThat(wb.getSheet("Daten").getRow(1).getCell(0).getStringCellValue()).isEqualTo("x1");
        }
    }

    @Test
    void textFillsPlaceholdersTypedAndNamedCell() throws Exception {
        try (XSSFWorkbook wb = workbook()) {
            var index = XlsxIndex.of(wb);
            var result = new QueryResult(List.of("ASOFDATE", "WERT"),
                    List.of(Arrays.asList(LocalDate.of(2026, 10, 31), new BigDecimal("12.5"))));
            new XlsxTextBinder().apply(index.find("Daten"),
                    new BindingConfig("Daten", BindingType.TEXT, "db", "SELECT ...", null, null, null, false),
                    new BindingData(Map.of(), result), new ValueFormatter(), report);
            XSSFSheet sheet = wb.getSheet("Daten");
            assertThat(sheet.getRow(6).getCell(0).getStringCellValue()).isEqualTo("Stand 31.10.2026");
            // Zelle nur mit Platzhalter: Zahl statt Text
            assertThat(sheet.getRow(7).getCell(0).getNumericCellValue()).isEqualTo(12.5);

            new XlsxTextBinder().apply(index.find("einzel"),
                    new BindingConfig("einzel", BindingType.TEXT, "db", "SELECT ...", null, null, null, false),
                    new BindingData(Map.of(), result), new ValueFormatter(), report);
            assertThat(sheet.getRow(0).getCell(3).getDateCellValue()).isNotNull();
        }
    }
}
