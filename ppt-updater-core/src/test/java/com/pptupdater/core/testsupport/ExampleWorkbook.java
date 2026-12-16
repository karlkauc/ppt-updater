package com.pptupdater.core.testsupport;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import org.apache.poi.ss.util.AreaReference;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFTable;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * Erzeugt {@code examples/beispiel-risiko.xlsx}: Export eines Risikosystems mit den Excel-Tabellen
 * {@code risk_allocation} und {@code stress_scenario} auf zwei Blättern (Datenquelle {@code risiko} der Demo). Über den
 * Tabellen steht eine Überschrift, wie in echten Exporten; abgefragt werden deshalb die Excel-Tabellen, nicht die
 * Blätter.
 *
 * <p>Die Werte entsprechen den gleichnamigen Tabellen in {@code beispiel-datenbank.sql}, die {@link ExampleDatabase}
 * daraus schreibt ({@code ExampleWorkbookTest} prüft das).
 */
public final class ExampleWorkbook {

    /** Name der Excel-Tabelle und damit der Tabelle in Abfragen. */
    public static final String TABLE = "risk_allocation";

    private static final LocalDate AS_OF = LocalDate.of(2026, 10, 31);

    /** Zeilen: Fonds, Stichtag, Risikoklasse, Anteil. */
    static final List<Object[]> ROWS = List.of(
            risk("F001", "Sehr niedrig", "0.05"), risk("F001", "Niedrig", "0.12"), risk("F001", "Mittel", "0.28"),
            risk("F001", "Erhöht", "0.27"), risk("F001", "Hoch", "0.18"), risk("F001", "Sehr hoch", "0.10"),
            risk("F002", "Sehr niedrig", "0.31"), risk("F002", "Niedrig", "0.38"), risk("F002", "Mittel", "0.19"),
            risk("F002", "Erhöht", "0.09"), risk("F002", "Hoch", "0.03"));

    /** Name der zweiten Excel-Tabelle: Stress-Szenarien. */
    public static final String STRESS_TABLE = "stress_scenario";

    /** Zeilen: Fonds, Stichtag, Szenario, Zeitraum, Ergebnis (Anteil), Reihenfolge. */
    static final List<Object[]> STRESS = List.of(
            stress("F001", "Aktienmärkte −20 %", "hypothetisch", "-0.1620", 1),
            stress("F001", "Zinsen +100 Bp.", "hypothetisch", "-0.0185", 2),
            stress("F001", "Zinsen −100 Bp.", "hypothetisch", "0.0160", 3),
            stress("F001", "Credit Spreads +100 Bp.", "hypothetisch", "-0.0045", 4),
            stress("F001", "US-Dollar −10 %", "hypothetisch", "-0.0470", 5),
            stress("F001", "Finanzkrise", "10/2007 – 03/2009", "-0.4310", 6),
            stress("F001", "Corona-Crash", "02/2020 – 03/2020", "-0.2780", 7),
            stress("F001", "Zinswende", "01/2022 – 10/2022", "-0.1930", 8),
            stress("F002", "Aktienmärkte −20 %", "hypothetisch", "0.0060", 1),
            stress("F002", "Zinsen +100 Bp.", "hypothetisch", "-0.0590", 2),
            stress("F002", "Zinsen −100 Bp.", "hypothetisch", "0.0630", 3),
            stress("F002", "Credit Spreads +100 Bp.", "hypothetisch", "-0.0140", 4),
            stress("F002", "US-Dollar −10 %", "hypothetisch", "-0.0020", 5),
            stress("F002", "Finanzkrise", "10/2007 – 03/2009", "0.0350", 6),
            stress("F002", "Corona-Crash", "02/2020 – 03/2020", "-0.0190", 7),
            stress("F002", "Zinswende", "01/2022 – 10/2022", "-0.1420", 8));

    private static Object[] risk(String fund, String riskClass, String share) {
        return new Object[] {fund, AS_OF, riskClass, new BigDecimal(share)};
    }

    private static Object[] stress(String fund, String scenario, String period, String pnl, int order) {
        return new Object[] {fund, AS_OF, scenario, period, new BigDecimal(pnl), order};
    }

    private ExampleWorkbook() {
    }

    public static void main(String[] args) throws IOException {
        Path target = Path.of(args.length > 0 ? args[0] : "examples/beispiel-risiko.xlsx");
        Files.createDirectories(target.toAbsolutePath().getParent());
        try (XSSFWorkbook wb = create(); OutputStream out = Files.newOutputStream(target)) {
            wb.write(out);
        }
        System.out.println("Beispiel-Arbeitsmappe geschrieben: " + target.toAbsolutePath());
    }

    public static XSSFWorkbook create() {
        XSSFWorkbook wb = new XSSFWorkbook();
        // feste Metadaten, damit die Datei bei jedem Erzeugen gleich bleibt
        wb.getProperties().getCoreProperties().setCreator("PPT Updater");
        wb.getProperties().getCoreProperties().setCreated(java.util.Optional.of(
                java.util.Date.from(java.time.Instant.parse("2026-11-01T00:00:00Z"))));

        XSSFSheet sheet = wb.createSheet("Risikoallokation");
        XSSFCellStyle title = wb.createCellStyle();
        XSSFFont bold = wb.createFont();
        bold.setBold(true);
        bold.setFontHeightInPoints((short) 14);
        title.setFont(bold);
        XSSFCellStyle date = wb.createCellStyle();
        date.setDataFormat(wb.getCreationHelper().createDataFormat().getFormat("dd.mm.yyyy"));
        XSSFCellStyle percent = wb.createCellStyle();
        percent.setDataFormat(wb.getCreationHelper().createDataFormat().getFormat("0 %"));

        sheet.createRow(0).createCell(0).setCellValue("Risikoallokation – Export Risikosystem");
        sheet.getRow(0).getCell(0).setCellStyle(title);

        int header = 2;
        String[] columns = {"fund_id", "as_of", "risk_class", "share"};
        XSSFRow head = sheet.createRow(header);
        for (int c = 0; c < columns.length; c++) {
            head.createCell(c).setCellValue(columns[c]);
        }
        for (int r = 0; r < ROWS.size(); r++) {
            Object[] values = ROWS.get(r);
            XSSFRow row = sheet.createRow(header + 1 + r);
            row.createCell(0).setCellValue((String) values[0]);
            row.createCell(1).setCellValue((LocalDate) values[1]);
            row.getCell(1).setCellStyle(date);
            row.createCell(2).setCellValue((String) values[2]);
            row.createCell(3).setCellValue(((BigDecimal) values[3]).doubleValue());
            row.getCell(3).setCellStyle(percent);
        }
        table(sheet, TABLE, header, ROWS.size(), columns.length);
        for (int c = 0; c < columns.length; c++) {
            sheet.setColumnWidth(c, 14 * 256);
        }

        // zweites Blatt mit eigener Excel-Tabelle: eine Quelle, mehrere Tabellen
        XSSFSheet stress = wb.createSheet("Stresstests");
        stress.createRow(0).createCell(0).setCellValue("Stress-Szenarien – Export Risikosystem");
        stress.getRow(0).getCell(0).setCellStyle(title);
        String[] stressColumns = {"fund_id", "as_of", "scenario", "period", "pnl", "sort_order"};
        XSSFRow stressHead = stress.createRow(header);
        for (int c = 0; c < stressColumns.length; c++) {
            stressHead.createCell(c).setCellValue(stressColumns[c]);
        }
        XSSFCellStyle pnl = wb.createCellStyle();
        pnl.setDataFormat(wb.getCreationHelper().createDataFormat().getFormat("0.0 %"));
        for (int r = 0; r < STRESS.size(); r++) {
            Object[] values = STRESS.get(r);
            XSSFRow row = stress.createRow(header + 1 + r);
            row.createCell(0).setCellValue((String) values[0]);
            row.createCell(1).setCellValue((LocalDate) values[1]);
            row.getCell(1).setCellStyle(date);
            row.createCell(2).setCellValue((String) values[2]);
            row.createCell(3).setCellValue((String) values[3]);
            row.createCell(4).setCellValue(((BigDecimal) values[4]).doubleValue());
            row.getCell(4).setCellStyle(pnl);
            row.createCell(5).setCellValue((Integer) values[5]);
        }
        table(stress, STRESS_TABLE, header, STRESS.size(), stressColumns.length);
        stress.setColumnWidth(2, 34 * 256);
        stress.setColumnWidth(3, 26 * 256);
        return wb;
    }

    private static void table(XSSFSheet sheet, String name, int header, int rows, int columns) {
        XSSFTable table = sheet.createTable(new AreaReference(new CellReference(header, 0),
                new CellReference(header + rows, columns - 1), sheet.getWorkbook().getSpreadsheetVersion()));
        table.setName(name);
        table.setDisplayName(name);
        table.getCTTable().addNewTableStyleInfo().setName("TableStyleMedium2");
        table.getCTTable().getTableStyleInfo().setShowRowStripes(true);
    }
}
