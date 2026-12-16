package com.pptupdater.core.binding;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.config.ColumnSpec;
import com.pptupdater.core.config.StyleRule;
import com.pptupdater.core.data.QueryResult;
import com.pptupdater.core.format.ValueFormatter;
import com.pptupdater.core.pptx.NamedShape;
import com.pptupdater.core.pptx.ShapeIndex;
import com.pptupdater.core.pptx.TableXml;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import org.apache.poi.xslf.usermodel.XSLFTable;
import org.openxmlformats.schemas.drawingml.x2006.main.CTTable;
import org.openxmlformats.schemas.drawingml.x2006.main.CTTableRow;

/**
 * Tabellen-Binding (F9): schreibt das Abfrageergebnis zeilenweise in eine Tabelle.
 *
 * <ul>
 *   <li>Die ersten {@code headerRows} Zeilen der Vorlage bleiben unverändert.</li>
 *   <li>Jede Zelle behält das Format der Vorlagenzelle.</li>
 *   <li>Mehr Ergebniszeilen als Datenzeilen: Die letzte Datenzeile wird kopiert.
 *       Weniger: Überzählige Zeilen werden entfernt. Beides erzeugt eine Warnung.</li>
 *   <li>Werte werden mit dem {@link ValueFormatter} geschrieben, optional mit Format je Spalte.</li>
 *   <li>Bedingte Formatierung ({@code rules}, siehe {@link StyleRule}) färbt einzelne Zellen ein.</li>
 * </ul>
 */
public final class TableBinder implements Binder<NamedShape> {

    /** Tabellenspalte: Spalte des Abfrageergebnisses und optionales Format. */
    public record Column(int resultIndex, String format) {
    }

    /** Ergebnis aller Regeln für eine Zelle. */
    public record CellStyle(String color, String fill, boolean bold, boolean italic) {

        CellStyle merge(StyleRule rule) {
            return new CellStyle(rule.color() != null ? rule.color() : color,
                    rule.fill() != null ? rule.fill() : fill, bold || rule.bold(), italic || rule.italic());
        }
    }

    @Override
    public void apply(List<NamedShape> targets, BindingConfig binding, BindingData data,
                      ValueFormatter formatter, BindingReport report) throws BindingException {
        QueryResult result = data.result();
        if (result == null) {
            throw new BindingException(tr("Tabellen-Binding braucht eine Abfrage"));
        }
        List<Column> columns = resolveColumns(binding, result);
        int headerRows = binding.effectiveHeaderRows();

        // Erst alles prüfen, dann ändern: bei einem Fehler bleibt jedes Shape wie in der Vorlage
        List<XSLFTable> tables = new ArrayList<>();
        for (NamedShape target : targets) {
            if (!(target.shape() instanceof XSLFTable table)) {
                throw new BindingException(tr("Shape auf Folie %d ist keine Tabelle, sondern %s",
                        target.slideNumber(), ShapeIndex.kindLabel(target.kind())));
            }
            int rows = TableXml.rows(TableXml.table(table)).size();
            if (rows <= headerRows + binding.effectiveFooterRows()) {
                throw new BindingException(tr("Tabelle auf Folie %d hat %d Zeile(n) bei %d Kopfzeile(n) und %d"
                        + " Fußzeile(n); dazwischen muss mindestens eine Datenzeile als Formatvorlage stehen",
                        target.slideNumber(), rows, headerRows, binding.effectiveFooterRows()));
            }
            tables.add(table);
        }

        String[][] cells = format(result, columns, formatter, report);
        CellStyle[][] styles = styles(binding, result, columns, data.colors());
        List<Integer> merge = mergeColumns(binding, result, columns);
        Map<String, Object> totals = totals(result, data.parameters());
        for (int i = 0; i < tables.size(); i++) {
            if (binding.dynamicColumns()) {
                TableXml.setColumnCount(tables.get(i), columns.size());
                writeHeaders(tables.get(i), headerRows, result, columns);
            }
            fill(tables.get(i), targets.get(i).slideNumber(), headerRows, binding.effectiveFooterRows(),
                    columns.size(), cells, styles, report, tables.size() > 1, binding.rowsPerSlide() != null);
            CTTable ct = TableXml.table(tables.get(i));
            int groups = 0;
            for (int c : merge) {
                groups += TableXml.mergeEqual(ct, c, headerRows, headerRows + cells.length);
            }
            if (groups > 0 && i == 0) {
                report.info(tr("%d Zellgruppe(n) verbunden", groups));
            }
            fillFooter(ct, binding.effectiveFooterRows(), totals, formatter, report);
        }
        report.info(tables.size() > 1
                ? tr("%d Zeilen, %d Spalten geschrieben in %d Tabellen", result.rowCount(), columns.size(),
                        tables.size())
                : tr("%d Zeilen, %d Spalten geschrieben", result.rowCount(), columns.size()));
        long styled = java.util.Arrays.stream(styles).flatMap(java.util.Arrays::stream).filter(s -> s != null).count();
        if (!binding.rules().isEmpty()) {
            report.info(styled == 1 ? tr("%d Zelle bedingt formatiert", styled) : tr("%d Zellen bedingt formatiert", styled));
        }
    }

    public static List<Column> resolveColumns(BindingConfig binding, QueryResult result)
            throws BindingException {
        List<Column> columns = new ArrayList<>();
        if (binding.columns().isEmpty()) {
            for (int i = 0; i < result.columns().size(); i++) {
                columns.add(new Column(i, null));
            }
            return columns;
        }
        List<String> missing = new ArrayList<>();
        for (String raw : binding.columns()) {
            ColumnSpec spec = ColumnSpec.parse(raw);
            OptionalInt index = result.columnIndex(spec.column());
            if (index.isEmpty()) {
                missing.add(spec.column());
            } else {
                columns.add(new Column(index.getAsInt(), spec.format()));
            }
        }
        if (!missing.isEmpty()) {
            throw new BindingException(tr("Spalte(n) %s fehlen im Abfrageergebnis; vorhanden: %s", missing,
                    result.columns()));
        }
        return columns;
    }

    /**
     * Wertet die Regeln aus; Spalten müssen in der Tabelle vorkommen, außer bei Regeln mit {@code row} (dann genügt
     * eine Spalte des Abfrageergebnisses). Spätere Regeln gewinnen.
     */
    public static CellStyle[][] styles(BindingConfig binding, QueryResult result, List<Column> columns,
                                        com.pptupdater.core.config.ColorConfig colors) throws BindingException {
        CellStyle[][] styles = new CellStyle[result.rowCount()][columns.size()];
        for (String text : binding.rules()) {
            StyleRule rule;
            try {
                rule = StyleRule.parse(text).resolve(colors);
            } catch (IllegalArgumentException e) {
                throw new BindingException(e.getMessage(), e);
            }
            OptionalInt index = result.columnIndex(rule.column());
            int tableColumn = -1;
            for (int c = 0; index.isPresent() && c < columns.size(); c++) {
                if (columns.get(c).resultIndex() == index.getAsInt()) {
                    tableColumn = c;
                    break;
                }
            }
            // Ganze Zeilen dürfen auch nach einer Spalte formatiert werden, die nicht angezeigt wird (z. B. ebene)
            if (tableColumn < 0 && !(rule.row() && index.isPresent())) {
                throw new BindingException(tr("Regel '%s': Spalte '%s' wird in der Tabelle nicht angezeigt", text,
                        rule.column()));
            }
            if (rule.hidden() || rule.line() != null) {
                throw new BindingException(tr("Regel '%s': 'hidden' und 'line' gelten nur für Formen (shape)", text));
            }
            for (int r = 0; r < result.rowCount(); r++) {
                if (rule.matches(result.rows().get(r).get(index.getAsInt()))) {
                    for (int c = rule.row() ? 0 : tableColumn; c < (rule.row() ? columns.size() : tableColumn + 1);
                            c++) {
                        CellStyle current = styles[r][c];
                        styles[r][c] = (current == null ? new CellStyle(null, null, false, false) : current)
                                .merge(rule);
                    }
                }
            }
        }
        return styles;
    }

    /** Formatiert alle Werte vorab; ein ungültiges Format ist ein Fehler, bevor etwas geändert wird. */
    private static String[][] format(QueryResult result, List<Column> columns, ValueFormatter formatter,
                                     BindingReport report) throws BindingException {
        String[][] cells = new String[result.rowCount()][columns.size()];
        for (int r = 0; r < result.rowCount(); r++) {
            List<Object> row = result.rows().get(r);
            for (int c = 0; c < columns.size(); c++) {
                Column column = columns.get(c);
                try {
                    cells[r][c] = formatter.format(row.get(column.resultIndex()), column.format());
                } catch (IllegalArgumentException e) {
                    throw new BindingException(tr("Spalte '%s': %s", result.columns().get(column.resultIndex()),
                            e.getMessage()), e);
                }
            }
        }
        return cells;
    }

    /** Spalten mit {@code mergeColumns} als Tabellenspalten; unbekannte Namen sind ein Fehler. */
    public static List<Integer> mergeColumns(BindingConfig binding, QueryResult result, List<Column> columns)
            throws BindingException {
        List<Integer> merge = new ArrayList<>();
        for (String name : binding.mergeColumns()) {
            OptionalInt index = result.columnIndex(name);
            int tableColumn = -1;
            for (int c = 0; index.isPresent() && c < columns.size(); c++) {
                if (columns.get(c).resultIndex() == index.getAsInt()) {
                    tableColumn = c;
                }
            }
            if (tableColumn < 0) {
                throw new BindingException(tr("'mergeColumns': Spalte '%s' wird in der Tabelle nicht angezeigt", name));
            }
            merge.add(tableColumn);
        }
        return merge;
    }

    /** Kopfzeile (letzte der Kopfzeilen) mit den Spaltennamen des Ergebnisses, bei {@code dynamicColumns}. */
    private static void writeHeaders(XSLFTable table, int headerRows, QueryResult result, List<Column> columns) {
        if (headerRows == 0) {
            return;
        }
        CTTableRow header = TableXml.rows(TableXml.table(table)).get(headerRows - 1);
        for (int c = 0; c < columns.size() && c < header.sizeOfTcArray(); c++) {
            TableXml.setCellText(header.getTcArray(c), result.columns().get(columns.get(c).resultIndex()));
        }
    }

    /**
     * Werte für Platzhalter in Fußzeilen: {@code {spalte}} ist die Summe der Spalte über alle Zeilen
     * (Name wie in der Abfrage und klein geschrieben), dazu die Laufparameter.
     */
    public static Map<String, Object> totals(QueryResult result, Map<String, Object> parameters) {
        Map<String, Object> values = new java.util.LinkedHashMap<>(parameters);
        for (int c = 0; c < result.columns().size(); c++) {
            java.math.BigDecimal sum = java.math.BigDecimal.ZERO;
            boolean numeric = false;
            for (List<Object> row : result.rows()) {
                if (row.get(c) instanceof Number n) {
                    sum = sum.add(new java.math.BigDecimal(n.toString()));
                    numeric = true;
                }
            }
            if (numeric) {
                values.put(result.columns().get(c), sum);
                values.put(result.columns().get(c).toLowerCase(java.util.Locale.ROOT), sum);
            }
        }
        values.put("anzahl", result.rowCount());
        values.put("count", result.rowCount());
        return values;
    }

    private static void fillFooter(CTTable table, int footerRows, Map<String, Object> values,
                                   ValueFormatter formatter, BindingReport report) {
        if (footerRows == 0) {
            return;
        }
        List<CTTableRow> rows = TableXml.rows(table);
        List<org.openxmlformats.schemas.drawingml.x2006.main.CTTextParagraph> paragraphs = new ArrayList<>();
        for (int r = rows.size() - footerRows; r < rows.size(); r++) {
            for (var cell : rows.get(r).getTcList()) {
                if (cell.isSetTxBody()) {
                    paragraphs.addAll(cell.getTxBody().getPList());
                }
            }
        }
        var replaced = com.pptupdater.core.pptx.TextReplacer.replace(paragraphs, p -> {
            Object value = values.get(p.name());
            if (value == null) {
                return java.util.Optional.empty();
            }
            try {
                return java.util.Optional.of(formatter.format(value, p.format()));
            } catch (IllegalArgumentException e) {
                return java.util.Optional.empty();
            }
        });
        replaced.unresolved().forEach(p -> report.warn(tr("Platzhalter %s in der Fußzeile nicht ersetzt", p.text())));
    }

    private static void fill(XSLFTable table, int slide, int headerRows, int footerRows, int columnCount,
                             String[][] cells, CellStyle[][] styles, BindingReport report, boolean several,
                             boolean paged) {
        String where = several ? " (" + tr("Folie %d", slide) + ")" : "";
        CTTable ct = TableXml.table(table);
        List<CTTableRow> rows = TableXml.rows(ct);
        int templateRows = rows.size() - headerRows - footerRows;
        int needed = cells.length;
        int tableColumns = TableXml.columnCount(ct);

        if (columnCount > tableColumns) {
            report.warn(tr("Abfrage liefert %d Spalten, Tabelle hat %d; überzählige Spalten werden nicht"
                    + " geschrieben", columnCount, tableColumns) + where);
        } else if (columnCount < tableColumns) {
            report.warn(tr("Abfrage liefert %d Spalten, Tabelle hat %d; restliche Zellen bleiben leer", columnCount,
                    tableColumns) + where);
        }
        if (needed == 0) {
            report.warn(tr("Abfrage lieferte keine Zeilen; alle Datenzeilen entfernt") + where);
        } else if (needed != templateRows && !paged) {
            report.warn((needed > templateRows
                    ? tr("Vorlage hat %d Datenzeile(n), Abfrage lieferte %d; %d Zeile(n) ergänzt", templateRows,
                            needed, needed - templateRows)
                    : tr("Vorlage hat %d Datenzeile(n), Abfrage lieferte %d; %d Zeile(n) entfernt", templateRows,
                            needed, templateRows - needed)) + where);
        }
        CTTableRow lastDataRow = rows.get(rows.size() - 1 - footerRows);
        if (needed > templateRows && TableXml.hasMergedCells(lastDataRow)) {
            report.warn(tr("Letzte Datenzeile enthält verbundene Zellen; ergänzte Zeilen prüfen") + where);
        }

        // Zeilenzahl anpassen: kopieren bzw. von hinten entfernen
        CTTableRow rowTemplate = (CTTableRow) lastDataRow.copy();
        for (int i = templateRows; i < needed; i++) {
            if (footerRows == 0) {
                TableXml.appendCopy(ct, rowTemplate);
            } else {
                TableXml.insertCopy(ct, rowTemplate, headerRows + i);
            }
        }
        for (int i = templateRows; i > needed; i--) {
            TableXml.removeRow(ct, headerRows + i - 1);
        }

        rows = TableXml.rows(ct);
        for (int r = 0; r < needed; r++) {
            CTTableRow row = rows.get(headerRows + r);
            for (int c = 0; c < row.sizeOfTcArray(); c++) {
                TableXml.setCellText(row.getTcArray(c), c < columnCount ? cells[r][c] : "");
                CellStyle style = c < columnCount ? styles[r][c] : null;
                if (style != null) {
                    TableXml.applyStyle(row.getTcArray(c), style.color(), style.fill(), style.bold(), style.italic());
                }
            }
        }
        TableXml.updateFrameHeight(table);
    }
}
