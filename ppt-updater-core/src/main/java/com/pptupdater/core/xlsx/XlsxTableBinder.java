package com.pptupdater.core.xlsx;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.binding.Binder;
import com.pptupdater.core.binding.BindingData;
import com.pptupdater.core.binding.BindingException;
import com.pptupdater.core.binding.BindingReport;
import com.pptupdater.core.binding.TableBinder;
import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.data.QueryResult;
import com.pptupdater.core.format.ValueFormatter;
import com.pptupdater.core.pptx.Placeholder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import org.apache.poi.ss.SpreadsheetVersion;
import org.apache.poi.ss.usermodel.CellCopyPolicy;
import org.apache.poi.ss.util.AreaReference;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFTable;

/**
 * Tabellen-Binding für Excel: schreibt das Abfrageergebnis in eine Excel-Tabelle oder einen benannten Bereich.
 *
 * <ul>
 *   <li>Kopf- und Ergebniszeile einer Excel-Tabelle bleiben; bei benannten Bereichen gelten {@code headerRows} und
 *       {@code footerRows}.</li>
 *   <li>Die letzte Datenzeile der Vorlage ist die Formatvorlage. Fehlende Zeilen werden dahinter eingefügt;
 *       Formeln, Namen, bedingte Formatierung, Tabellenbereich und Charts, deren Bereich bei ihr endet, wachsen mit.
 *       Überzählige Zeilen werden am Ende entfernt.</li>
 *   <li>Werte werden mit Typ geschrieben (Zahl, Datum); Spalten mit Format (z. B. {@code "wert:0,0 %"}) als Text.
 *       Spalten rechts der Abfrage (z. B. Formeln) bleiben unverändert.</li>
 * </ul>
 */
final class XlsxTableBinder implements Binder<XlsxTarget> {

    private static final CellCopyPolicy COPY = new CellCopyPolicy.Builder().cellStyle(true).cellValue(true)
            .cellFormula(true).mergedRegions(true).rowHeight(true).build();

    /** Baut das Verzeichnis der Ziele neu auf (Bereiche haben sich verschoben). */
    private final Runnable reindex;

    XlsxTableBinder(Runnable reindex) {
        this.reindex = reindex;
    }

    /** Aufbau eines Ziels: Kopfzeilen oben, Datenzeilen, Fußzeilen unten. */
    private record Layout(XlsxTarget.Range range, int headerRows, int footerRows) {

        int dataFirst() {
            return range.area().getFirstRow() + headerRows;
        }

        int dataLast() {
            return range.area().getLastRow() - footerRows;
        }

        int templateRows() {
            return dataLast() - dataFirst() + 1;
        }

        int width() {
            return range.area().getLastColumn() - range.area().getFirstColumn() + 1;
        }
    }

    @Override
    public void apply(List<XlsxTarget> targets, BindingConfig binding, BindingData data, ValueFormatter formatter,
                      BindingReport report) throws BindingException {
        QueryResult result = data.result();
        if (result == null) {
            throw new BindingException(tr("Tabellen-Binding braucht eine Abfrage"));
        }
        List<TableBinder.Column> columns = TableBinder.resolveColumns(binding, result);

        // Erst alles prüfen, dann ändern
        List<Layout> layouts = new ArrayList<>();
        for (XlsxTarget target : targets) {
            if (!(target instanceof XlsxTarget.Range range) || range.wholeSheet()) {
                throw new BindingException(tr("Ziel %s ist keine Excel-Tabelle und kein benannter Bereich, sondern %s",
                        target.location(), com.pptupdater.core.pptx.ShapeIndex.kindLabel(target.kind())));
            }
            XSSFTable table = range.table();
            int header = table != null ? table.getHeaderRowCount() : binding.effectiveHeaderRows();
            int footer = table != null ? table.getTotalsRowCount() : binding.effectiveFooterRows();
            Layout layout = new Layout(range, header, footer);
            if (layout.templateRows() < 1) {
                throw new BindingException(tr("%s hat %d Zeile(n) bei %d Kopfzeile(n) und %d Fußzeile(n); dazwischen"
                        + " muss mindestens eine Datenzeile als Formatvorlage stehen", range.location(),
                        range.area().getNumberOfCells() / layout.width(), header, footer));
            }
            if (binding.dynamicColumns() && header == 0) {
                throw new BindingException(tr("'dynamicColumns' braucht eine Kopfzeile (%s)", range.location()));
            }
            layouts.add(layout);
        }
        Object[][] values = values(result, columns, formatter);
        TableBinder.CellStyle[][] styles = TableBinder.styles(binding, result, columns, data.colors());
        List<Integer> merge = TableBinder.mergeColumns(binding, result, columns);
        Map<String, Object> totals = TableBinder.totals(result, data.parameters());
        XlsxCells cells = new XlsxCells(targets.getFirst().sheet().getWorkbook(), formatter);

        for (Layout layout : layouts) {
            String where = layouts.size() > 1 ? " (" + layout.range().location() + ")" : "";
            layout = binding.dynamicColumns() ? resizeColumns(layout, result, columns) : layout;
            fill(layout, columns.size(), values, styles, cells, report, where);
            for (int c : merge) {
                mergeEqual(layout, c, values.length);
            }
            fillFooter(layout, values.length, totals, formatter, report);
        }
        reindex.run();
        report.info(layouts.size() > 1
                ? tr("%d Zeilen, %d Spalten geschrieben in %d Tabellen", result.rowCount(), columns.size(),
                        layouts.size())
                : tr("%d Zeilen, %d Spalten geschrieben", result.rowCount(), columns.size()));
        long styled = java.util.Arrays.stream(styles).flatMap(java.util.Arrays::stream).filter(Objects::nonNull)
                .count();
        if (!binding.rules().isEmpty()) {
            report.info(styled == 1 ? tr("%d Zelle bedingt formatiert", styled)
                    : tr("%d Zellen bedingt formatiert", styled));
        }
    }

    /** Werte je Zelle: mit Format als Text, sonst der Wert selbst. Ein ungültiges Format ist ein Fehler. */
    private static Object[][] values(QueryResult result, List<TableBinder.Column> columns, ValueFormatter formatter)
            throws BindingException {
        Object[][] values = new Object[result.rowCount()][columns.size()];
        for (int r = 0; r < result.rowCount(); r++) {
            for (int c = 0; c < columns.size(); c++) {
                TableBinder.Column column = columns.get(c);
                Object value = result.rows().get(r).get(column.resultIndex());
                try {
                    values[r][c] = column.format() == null ? value : formatter.format(value, column.format());
                } catch (IllegalArgumentException e) {
                    throw new BindingException(tr("Spalte '%s': %s", result.columns().get(column.resultIndex()),
                            e.getMessage()), e);
                }
            }
        }
        return values;
    }

    private static void fill(Layout layout, int columnCount, Object[][] values, TableBinder.CellStyle[][] styles,
                             XlsxCells cells, BindingReport report, String where) {
        XlsxTarget.Range range = layout.range();
        XSSFSheet sheet = range.sheet();
        int width = layout.width();
        int templateRows = layout.templateRows();
        int needed = values.length;
        if (columnCount > width) {
            report.warn(tr("Abfrage liefert %d Spalten, Tabelle hat %d; überzählige Spalten werden nicht"
                    + " geschrieben", columnCount, width) + where);
        } else if (columnCount < width) {
            report.warn(tr("Abfrage liefert %d Spalten, Tabelle hat %d; Spalten rechts davon bleiben unverändert",
                    columnCount, width) + where);
        }
        if (needed == 0) {
            report.warn(tr("Abfrage lieferte keine Zeilen; eine leere Datenzeile bleibt stehen") + where);
        } else if (needed != templateRows) {
            report.warn((needed > templateRows
                    ? tr("Vorlage hat %d Datenzeile(n), Abfrage lieferte %d; %d Zeile(n) ergänzt", templateRows,
                            needed, needed - templateRows)
                    : tr("Vorlage hat %d Datenzeile(n), Abfrage lieferte %d; %d Zeile(n) entfernt", templateRows,
                            needed, templateRows - needed)) + where);
        }
        int rows = Math.max(1, needed);
        int delta = rows - templateRows;
        int dataFirst = layout.dataFirst();
        int dataLast = layout.dataLast();
        var workbook = sheet.getWorkbook();
        if (delta > 0) {
            // hinter der letzten Datenzeile einfügen; Bereiche, die bei ihr enden, wachsen mit (wie in Excel)
            int below = dataLast + 1;
            if (below <= sheet.getLastRowNum()) {
                sheet.shiftRows(below, sheet.getLastRowNum(), delta, true, false);
                XlsxRefs.charts(workbook, sheet, XlsxRefs.move(below, delta));
            }
            XSSFRow template = sheet.getRow(dataLast);
            for (int r = below; r < below + delta; r++) {
                if (template != null) {
                    sheet.copyRows(List.of(template), r, COPY);
                }
            }
            XlsxRefs.Rule grow = XlsxRefs.endAt(dataLast, dataLast + delta);
            XlsxRefs.formulas(workbook, sheet, grow);
            XlsxRefs.charts(workbook, sheet, grow);
        } else if (delta < 0) {
            // die letzten Datenzeilen entfernen; Bereiche, die in ihnen enden, enden vorher
            int keep = dataLast + delta;
            XlsxRefs.Rule shrink = XlsxRefs.shrink(keep + 1, dataLast);
            XlsxRefs.formulas(workbook, sheet, shrink);
            XlsxRefs.charts(workbook, sheet, shrink);
            for (int i = sheet.getNumMergedRegions() - 1; i >= 0; i--) {
                CellRangeAddress m = sheet.getMergedRegion(i);
                if (m.getFirstRow() > keep && m.getLastRow() <= dataLast) {
                    sheet.removeMergedRegion(i);
                }
            }
            for (int r = keep + 1; r <= dataLast; r++) {
                XSSFRow row = sheet.getRow(r);
                if (row != null) {
                    sheet.removeRow(row);
                }
            }
            int below = dataLast + 1;
            if (below <= sheet.getLastRowNum()) {
                sheet.shiftRows(below, sheet.getLastRowNum(), delta, true, false);
                XlsxRefs.charts(workbook, sheet, XlsxRefs.move(below, delta));
            }
        }
        if (delta != 0) {
            resizeArea(range, new CellRangeAddress(range.area().getFirstRow(), range.area().getLastRow() + delta,
                    range.area().getFirstColumn(), range.area().getLastColumn()));
        }

        int firstCol = range.area().getFirstColumn();
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < Math.min(columnCount, width); c++) {
                XSSFCell cell = XlsxCells.cell(sheet, dataFirst + r, firstCol + c);
                if (needed == 0) {
                    cell.setBlank();
                    continue;
                }
                cells.write(cell, values[r][c]);
                TableBinder.CellStyle style = styles[r][c];
                if (style != null) {
                    cells.apply(cell, style.color(), style.fill(), style.bold(), style.italic());
                }
            }
        }
    }

    /** Neuer Umfang für Excel-Tabelle bzw. benannten Bereich. */
    private static void resizeArea(XlsxTarget.Range range, CellRangeAddress area) {
        AreaReference ref = new AreaReference(new CellReference(area.getFirstRow(), area.getFirstColumn()),
                new CellReference(area.getLastRow(), area.getLastColumn()), SpreadsheetVersion.EXCEL2007);
        if (range.table() != null) {
            XSSFTable table = range.table();
            table.setArea(ref);
            var ct = table.getCTTable();
            if (ct.isSetAutoFilter()) {
                int footer = table.getTotalsRowCount();
                ct.getAutoFilter().setRef(new CellRangeAddress(area.getFirstRow(), area.getLastRow() - footer,
                        area.getFirstColumn(), area.getLastColumn()).formatAsString());
            }
        }
        if (range.definedName() != null) {
            range.definedName().setRefersToFormula(area.formatAsString(range.sheet().getSheetName(), true));
        }
    }

    /**
     * {@code dynamicColumns}: Spaltenzahl an die Abfrage anpassen (neue Spalten übernehmen das Format der letzten)
     * und die Spaltennamen in die (letzte) Kopfzeile schreiben.
     */
    private static Layout resizeColumns(Layout layout, QueryResult result, List<TableBinder.Column> columns) {
        XlsxTarget.Range range = layout.range();
        XSSFSheet sheet = range.sheet();
        CellRangeAddress area = range.area();
        int firstCol = area.getFirstColumn();
        int lastCol = firstCol + columns.size() - 1;
        for (int r = area.getFirstRow(); r <= area.getLastRow(); r++) {
            XSSFRow row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            XSSFCell last = row.getCell(area.getLastColumn());
            for (int c = area.getLastColumn() + 1; c <= lastCol; c++) {
                XSSFCell cell = XlsxCells.cell(sheet, r, c);
                if (last != null) {
                    cell.setCellStyle(last.getCellStyle());
                }
            }
            for (int c = lastCol + 1; c <= area.getLastColumn(); c++) {
                XSSFCell cell = row.getCell(c);
                if (cell != null) {
                    row.removeCell(cell);
                }
            }
        }
        int headerRow = area.getFirstRow() + layout.headerRows() - 1;
        for (int c = 0; c < columns.size(); c++) {
            XlsxCells.cell(sheet, headerRow, firstCol + c).setCellValue(
                    result.columns().get(columns.get(c).resultIndex()));
        }
        CellRangeAddress resized = new CellRangeAddress(area.getFirstRow(), area.getLastRow(), firstCol, lastCol);
        if (range.table() != null) {
            XSSFTable table = range.table();
            while (table.getColumnCount() < columns.size()) {
                table.createColumn(null);
            }
            while (table.getColumnCount() > columns.size()) {
                table.removeColumn(table.getColumnCount() - 1);
            }
        }
        resizeArea(range, resized);
        if (range.table() != null) {
            range.table().updateHeaders();
        }
        return new Layout(new XlsxTarget.Range(range.name(), sheet, resized, range.table(), range.definedName()),
                layout.headerRows(), layout.footerRows());
    }

    /** Verbindet gleiche aufeinanderfolgende Werte einer Spalte über die Datenzeilen. */
    private static void mergeEqual(Layout layout, int column, int rows) {
        XSSFSheet sheet = layout.range().sheet();
        int col = layout.range().area().getFirstColumn() + column;
        int first = layout.dataFirst();
        int start = 0;
        for (int r = 1; r <= rows; r++) {
            Object a = value(XlsxCells.cell(sheet, first + start, col));
            boolean same = r < rows && Objects.equals(a, value(XlsxCells.cell(sheet, first + r, col)));
            if (!same) {
                if (r - 1 > start) {
                    for (int i = sheet.getNumMergedRegions() - 1; i >= 0; i--) {
                        CellRangeAddress m = sheet.getMergedRegion(i);
                        if (m.intersects(new CellRangeAddress(first + start, first + r - 1, col, col))) {
                            sheet.removeMergedRegion(i);
                        }
                    }
                    for (int i = start + 1; i < r; i++) {
                        XlsxCells.cell(sheet, first + i, col).setBlank();
                    }
                    sheet.addMergedRegion(new CellRangeAddress(first + start, first + r - 1, col, col));
                }
                start = r;
            }
        }
    }

    private static Object value(XSSFCell cell) {
        return switch (cell.getCellType()) {
            case NUMERIC -> cell.getNumericCellValue();
            case STRING -> cell.getStringCellValue();
            case BOOLEAN -> cell.getBooleanCellValue();
            default -> null;
        };
    }

    /** Platzhalter in Fußzeilen: Summen der Spalten, Anzahl und Laufparameter. */
    private static void fillFooter(Layout layout, int rows, Map<String, Object> values, ValueFormatter formatter,
                                   BindingReport report) {
        if (layout.footerRows() == 0) {
            return;
        }
        XSSFSheet sheet = layout.range().sheet();
        int firstFooter = layout.dataFirst() + Math.max(1, rows);
        XlsxCells cells = new XlsxCells(sheet.getWorkbook(), formatter);
        var area = layout.range().area();
        for (int r = firstFooter; r < firstFooter + layout.footerRows(); r++) {
            XSSFRow row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (int c = area.getFirstColumn(); c <= area.getLastColumn(); c++) {
                XSSFCell cell = row.getCell(c);
                String text = XlsxCells.text(cell);
                if (text == null || text.indexOf('{') < 0) {
                    continue;
                }
                Matcher m = Placeholder.PATTERN.matcher(text);
                if (m.matches() && m.group(2) == null && values.containsKey(m.group(1))) {
                    cells.write(cell, values.get(m.group(1)));
                    continue;
                }
                StringBuilder sb = new StringBuilder();
                m.reset();
                while (m.find()) {
                    Object value = values.get(m.group(1));
                    String replacement = m.group();
                    if (value == null) {
                        report.warn(tr("Platzhalter %s in der Fußzeile nicht ersetzt", m.group()));
                    } else {
                        try {
                            replacement = formatter.format(value, m.group(2));
                        } catch (IllegalArgumentException e) {
                            report.warn(tr("Platzhalter %s in der Fußzeile nicht ersetzt", m.group()));
                        }
                    }
                    m.appendReplacement(sb, Matcher.quoteReplacement(replacement));
                }
                m.appendTail(sb);
                cell.setCellValue(sb.toString());
            }
        }
    }
}
