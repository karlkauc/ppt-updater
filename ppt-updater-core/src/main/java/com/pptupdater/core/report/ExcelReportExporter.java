package com.pptupdater.core.report;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.config.BindingType;
import com.pptupdater.core.io.AtomicFiles;
import com.pptupdater.core.run.BindingResult;
import com.pptupdater.core.run.BindingStatus;
import com.pptupdater.core.run.RunReport;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * Exportiert ein Protokoll als Excel-Datei (F18): Kopfdaten des Laufs und eine Zeile je Binding mit Status,
 * Datenquelle, Abfrage und Meldungen. Die Datei lässt sich weitergeben und archivieren.
 */
public final class ExcelReportExporter {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss");

    private final ZoneId zone;

    public ExcelReportExporter() {
        this(ZoneId.systemDefault());
    }

    /** @param zone Zeitzone für den Startzeitpunkt */
    public ExcelReportExporter(ZoneId zone) {
        this.zone = zone;
    }

    /** Standardname neben der Protokolldatei: {@code …protokoll.json} → {@code …protokoll.xlsx}. */
    public static Path defaultTarget(Path reportJson) {
        String name = reportJson.getFileName().toString().replaceFirst("\\.json$", "") + ".xlsx";
        return reportJson.resolveSibling(name);
    }

    public void export(RunReport report, Path target) throws IOException {
        AtomicFiles.write(target, out -> {
            try (XSSFWorkbook wb = build(report)) {
                wb.write(out);
            }
        });
    }

    XSSFWorkbook build(RunReport report) {
        XSSFWorkbook wb = new XSSFWorkbook();
        Styles s = new Styles(wb);
        XSSFSheet sheet = wb.createSheet(tr("Protokoll"));

        int r = 0;
        Row title = sheet.createRow(r++);
        title.createCell(0).setCellValue(tr("Protokoll: %s", report.presentation()));
        title.getCell(0).setCellStyle(s.title);
        r++;
        r = info(sheet, r, s, tr("Gesamtstatus"), report.status().label(), s.status(report.status()));
        r = info(sheet, r, s, tr("Start"), TIME.format(report.startedAt().atZone(zone)), s.value);
        r = info(sheet, r, s, tr("Dauer"), String.format("%.1f s", report.durationMs() / 1000.0), s.value);
        for (Map.Entry<String, String> p : report.parameters().entrySet()) {
            r = info(sheet, r, s, tr("Parameter %s", p.getKey()), p.getValue(), s.value);
        }
        r = info(sheet, r, s, tr("Ausgabe"), report.output(), s.value);
        r = info(sheet, r, s, tr("Vorlage"), report.template(), s.value);
        r = info(sheet, r, s, tr("Prüfsumme Vorlage (SHA-256)"), report.templateSha256(), s.value);
        r = info(sheet, r, s, tr("Konfiguration"), report.configFile(), s.value);
        r = info(sheet, r, s, tr("Bindings"), tr("%d OK, %d Warnung, %d Fehler, %d übersprungen",
                report.count(BindingStatus.OK), report.count(BindingStatus.WARNING),
                report.count(BindingStatus.ERROR), report.count(BindingStatus.SKIPPED)), s.value);
        if (!report.startedBy().isEmpty()) {
            r = info(sheet, r, s, tr("Gestartet von"), report.startedBy(), s.value);
        }
        r = info(sheet, r, s, tr("App-Version"), report.appVersion(), s.value);
        r++;

        List<String> headers = List.of(tr("Status"), tr("Shape"), tr("Typ"), tr("Folien"), tr("Datenquelle"), tr("Zeilen"),
                tr("Dauer (ms)"), tr("Meldungen"), tr("Abfrage"), tr("Herkunft der Werte"),
                tr("Prüfsumme Daten (SHA-256)"));
        int headerRow = r;
        Row header = sheet.createRow(r++);
        for (int c = 0; c < headers.size(); c++) {
            header.createCell(c).setCellValue(headers.get(c));
            header.getCell(c).setCellStyle(s.header);
        }
        for (BindingResult b : report.bindings()) {
            Row row = sheet.createRow(r++);
            cell(row, 0, b.status().label(), s.status(b.status()));
            cell(row, 1, b.shape(), s.cell);
            cell(row, 2, typeLabel(b.type()), s.cell);
            cell(row, 3, b.slides().stream().map(String::valueOf).collect(Collectors.joining(", ")), s.cell);
            cell(row, 4, b.source() == null ? "" : b.source(), s.cell);
            if (b.rows() == null) {
                cell(row, 5, "", s.cell);
            } else {
                row.createCell(5).setCellValue(b.rows());
                row.getCell(5).setCellStyle(s.number);
            }
            row.createCell(6).setCellValue(b.durationMs());
            row.getCell(6).setCellStyle(s.number);
            cell(row, 7, String.join("\n", b.messages()), s.wrap);
            cell(row, 8, b.query() == null ? "" : b.query(), s.code);
            cell(row, 9, b.origins().stream().map(o -> o.placeholder() + " = " + o.value() + " ← " + o.origin())
                    .collect(Collectors.joining("\n")), s.wrap);
            cell(row, 10, b.dataSha256() == null ? "" : b.dataSha256(), s.code);
        }
        for (var k : report.checks()) {
            Row row = sheet.createRow(r++);
            cell(row, 0, k.status().label(), s.status(k.status()));
            cell(row, 1, k.name(), s.cell);
            cell(row, 2, k.blocking() ? tr("Prüfung (blockierend)") : tr("Prüfung"), s.cell);
            cell(row, 3, "", s.cell);
            cell(row, 4, k.source() == null ? "" : k.source(), s.cell);
            if (k.rows() == null) {
                cell(row, 5, "", s.cell);
            } else {
                row.createCell(5).setCellValue(k.rows());
                row.getCell(5).setCellStyle(s.number);
            }
            row.createCell(6).setCellValue(k.durationMs());
            row.getCell(6).setCellStyle(s.number);
            cell(row, 7, String.join("\n", k.messages()), s.wrap);
            cell(row, 8, k.query() == null ? "" : k.query(), s.code);
        }

        // erste Spalte breit genug für die Bezeichnungen der Kopfdaten
        int[] widths = {30, 24, 10, 10, 16, 9, 11, 60, 70, 50, 30};
        for (int c = 0; c < widths.length; c++) {
            sheet.setColumnWidth(c, widths[c] * 256);
        }
        if (!report.bindings().isEmpty()) {
            sheet.setAutoFilter(new CellRangeAddress(headerRow, r - 1, 0, headers.size() - 1));
        }
        sheet.createFreezePane(0, headerRow + 1);
        sheet.getPrintSetup().setLandscape(true);
        sheet.setFitToPage(true);
        sheet.getPrintSetup().setFitWidth((short) 1);
        sheet.getPrintSetup().setFitHeight((short) 0);
        return wb;
    }

    private static int info(XSSFSheet sheet, int r, Styles s, String label, String value, CellStyle valueStyle) {
        Row row = sheet.createRow(r);
        cell(row, 0, label, s.label);
        cell(row, 1, value, valueStyle);
        sheet.addMergedRegion(new CellRangeAddress(r, r, 1, 8));
        return r + 1;
    }

    private static void cell(Row row, int c, String value, CellStyle style) {
        row.createCell(c).setCellValue(value);
        row.getCell(c).setCellStyle(style);
    }

    private static String typeLabel(BindingType type) {
        return switch (type) {
            case TEXT -> tr("Text");
            case TABLE -> tr("Tabelle");
            case CHART -> tr("Chart");
            case SLIDE -> tr("Folie");
            case IMAGE -> tr("Bild");
            case SHAPE -> tr("Form");
        };
    }

    /** Zellformate. */
    private static final class Styles {
        final CellStyle title;
        final CellStyle label;
        final CellStyle value;
        final CellStyle header;
        final CellStyle cell;
        final CellStyle number;
        final CellStyle wrap;
        final CellStyle code;
        final Map<BindingStatus, CellStyle> status;

        Styles(XSSFWorkbook wb) {
            Font bold = wb.createFont();
            bold.setBold(true);
            Font big = wb.createFont();
            big.setBold(true);
            big.setFontHeightInPoints((short) 14);
            Font mono = wb.createFont();
            mono.setFontName("Consolas");
            mono.setFontHeightInPoints((short) 9);

            title = wb.createCellStyle();
            title.setFont(big);
            label = wb.createCellStyle();
            label.setFont(bold);
            value = wb.createCellStyle();
            header = bordered(wb);
            header.setFont(bold);
            fill((XSSFCellStyle) header, 0xD9E2EC);
            cell = bordered(wb);
            number = bordered(wb);
            number.setDataFormat(wb.createDataFormat().getFormat("#,##0"));
            wrap = bordered(wb);
            wrap.setWrapText(true);
            code = bordered(wb);
            code.setWrapText(true);
            code.setFont(mono);
            status = Map.of(
                    BindingStatus.OK, statusStyle(wb, bold, 0xD4EDDA),
                    BindingStatus.WARNING, statusStyle(wb, bold, 0xFFF3CD),
                    BindingStatus.ERROR, statusStyle(wb, bold, 0xF8D7DA),
                    BindingStatus.SKIPPED, statusStyle(wb, bold, 0xE9ECEF));
        }

        CellStyle status(BindingStatus s) {
            return status.get(s);
        }

        private static CellStyle bordered(XSSFWorkbook wb) {
            CellStyle style = wb.createCellStyle();
            style.setBorderBottom(BorderStyle.THIN);
            style.setBorderTop(BorderStyle.THIN);
            style.setBorderLeft(BorderStyle.THIN);
            style.setBorderRight(BorderStyle.THIN);
            style.setBottomBorderColor(IndexedColors.GREY_25_PERCENT.getIndex());
            style.setTopBorderColor(IndexedColors.GREY_25_PERCENT.getIndex());
            style.setLeftBorderColor(IndexedColors.GREY_25_PERCENT.getIndex());
            style.setRightBorderColor(IndexedColors.GREY_25_PERCENT.getIndex());
            style.setVerticalAlignment(VerticalAlignment.TOP);
            return style;
        }

        private static CellStyle statusStyle(XSSFWorkbook wb, Font bold, int rgb) {
            CellStyle style = bordered(wb);
            style.setFont(bold);
            fill((XSSFCellStyle) style, rgb);
            return style;
        }

        private static void fill(XSSFCellStyle style, int rgb) {
            style.setFillForegroundColor(new XSSFColor(new byte[] {(byte) (rgb >> 16), (byte) (rgb >> 8), (byte) rgb},
                    null));
            style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        }
    }
}
