package com.pptupdater.core.docx;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.binding.Binder;
import com.pptupdater.core.binding.BindingData;
import com.pptupdater.core.binding.BindingException;
import com.pptupdater.core.binding.BindingReport;
import com.pptupdater.core.binding.TableBinder;
import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.data.QueryResult;
import com.pptupdater.core.format.ValueFormatter;
import com.pptupdater.core.pptx.ShapeIndex;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTP;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTRow;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTbl;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTc;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTcPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTText;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STMerge;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STShd;

/**
 * Tabellen-Binding für Word, wie bei PowerPoint: Die ersten {@code headerRows} Zeilen (Standard 1) und die letzten
 * {@code footerRows} Zeilen bleiben stehen; die letzte Datenzeile dazwischen ist die Formatvorlage für alle Zeilen.
 * Fehlende Zeilen werden als Kopie dahinter eingefügt, überzählige entfernt. Platzhalter in Fußzeilen erhalten
 * Summen ({@code {spalte}}) und die Anzahl ({@code {anzahl}}).
 */
final class DocxTableBinder implements Binder<DocxTarget> {

    @Override
    public void apply(List<DocxTarget> targets, BindingConfig binding, BindingData data, ValueFormatter formatter,
                      BindingReport report) throws BindingException {
        QueryResult result = data.result();
        if (result == null) {
            throw new BindingException(tr("Tabellen-Binding braucht eine Abfrage"));
        }
        if (binding.dynamicColumns()) {
            throw new BindingException(tr("'dynamicColumns' gibt es nur für PowerPoint- und Excel-Vorlagen"));
        }
        int header = binding.effectiveHeaderRows();
        int footer = binding.effectiveFooterRows();
        List<CTTbl> tables = new ArrayList<>();
        for (DocxTarget target : targets) {
            if (!(target instanceof DocxTarget.Table t)) {
                throw new BindingException(tr("Ziel %s ist keine Tabelle, sondern %s", target.location(),
                        ShapeIndex.kindLabel(target.kind())));
            }
            int rows = t.table().sizeOfTrArray();
            if (rows <= header + footer) {
                throw new BindingException(tr("%s hat %d Zeile(n) bei %d Kopfzeile(n) und %d Fußzeile(n); dazwischen"
                        + " muss mindestens eine Datenzeile als Formatvorlage stehen", target.location(), rows,
                        header, footer));
            }
            tables.add(t.table());
        }
        List<TableBinder.Column> columns = TableBinder.resolveColumns(binding, result);
        String[][] values = format(result, columns, formatter);
        TableBinder.CellStyle[][] styles = TableBinder.styles(binding, result, columns, data.colors());
        List<Integer> merge = TableBinder.mergeColumns(binding, result, columns);
        Map<String, Object> totals = TableBinder.totals(result, data.parameters());

        for (int i = 0; i < tables.size(); i++) {
            String where = tables.size() > 1 ? " (" + targets.get(i).location() + ")" : "";
            CTTbl table = tables.get(i);
            fill(table, header, footer, columns.size(), values, styles, report, where);
            for (int c : merge) {
                mergeEqual(table, c, header, values);
            }
            fillFooter(table, footer, totals, formatter, report);
        }
        report.info(tables.size() > 1
                ? tr("%d Zeilen, %d Spalten geschrieben in %d Tabellen", result.rowCount(), columns.size(),
                        tables.size())
                : tr("%d Zeilen, %d Spalten geschrieben", result.rowCount(), columns.size()));
        long styled = Arrays.stream(styles).flatMap(Arrays::stream).filter(Objects::nonNull).count();
        if (!binding.rules().isEmpty()) {
            report.info(styled == 1 ? tr("%d Zelle bedingt formatiert", styled)
                    : tr("%d Zellen bedingt formatiert", styled));
        }
    }

    /** Formatiert alle Werte vorab; ein ungültiges Format ist ein Fehler, bevor etwas geändert wird. */
    private static String[][] format(QueryResult result, List<TableBinder.Column> columns, ValueFormatter formatter)
            throws BindingException {
        String[][] cells = new String[result.rowCount()][columns.size()];
        for (int r = 0; r < result.rowCount(); r++) {
            List<Object> row = result.rows().get(r);
            for (int c = 0; c < columns.size(); c++) {
                TableBinder.Column column = columns.get(c);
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

    private static void fill(CTTbl table, int header, int footer, int columnCount, String[][] values,
                             TableBinder.CellStyle[][] styles, BindingReport report, String where) {
        int templateRows = table.sizeOfTrArray() - header - footer;
        int needed = values.length;
        int width = table.getTrArray(header + templateRows - 1).sizeOfTcArray();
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
        int last = header + templateRows - 1;
        CTRow template = (CTRow) table.getTrArray(last).copy();
        for (int r = templateRows; r < rows; r++) {
            table.insertNewTr(last + 1).set(template);
        }
        for (int r = templateRows; r > rows; r--) {
            table.removeTr(header + r - 1);
        }
        for (int r = 0; r < rows; r++) {
            CTRow row = table.getTrArray(header + r);
            for (int c = 0; c < Math.min(columnCount, row.sizeOfTcArray()); c++) {
                CTTc cell = row.getTcArray(c);
                List<org.openxmlformats.schemas.wordprocessingml.x2006.main.CTR> runs =
                        setCellText(cell, needed == 0 ? "" : values[r][c]);
                TableBinder.CellStyle style = needed == 0 ? null : styles[r][c];
                if (style != null) {
                    DocxText.style(runs, style.color(), null, style.bold(), style.italic());
                    if (style.fill() != null) {
                        CTTcPr pr = cell.isSetTcPr() ? cell.getTcPr() : cell.addNewTcPr();
                        var shd = pr.isSetShd() ? pr.getShd() : pr.addNewShd();
                        shd.setVal(STShd.CLEAR);
                        shd.setColor("auto");
                        shd.setFill(style.fill());
                    }
                }
            }
        }
    }

    /**
     * Setzt den Text einer Zelle: im ersten Absatz mit dessen Formatierung, weitere Absätze werden entfernt.
     *
     * @return die Runs mit dem Text
     */
    static List<org.openxmlformats.schemas.wordprocessingml.x2006.main.CTR> setCellText(CTTc cell, String text) {
        while (cell.sizeOfPArray() > 1) {
            cell.removeP(cell.sizeOfPArray() - 1);
        }
        CTP p = cell.sizeOfPArray() == 0 ? cell.addNewP() : cell.getPArray(0);
        List<CTText> texts = DocxText.texts(p);
        if (texts.isEmpty()) {
            var format = p.isSetPPr() && p.getPPr().isSetRPr() ? p.getPPr().getRPr() : null;
            DocxText.appendRun(p, format == null ? null : rPr(format), text);
            return p.getRList();
        }
        return List.of(DocxText.setAll(texts, text));
    }

    /** Zeichenformat der Absatzmarke als Zeichenformat eines Runs (gleiche Kindelemente). */
    private static org.openxmlformats.schemas.wordprocessingml.x2006.main.CTRPr rPr(
            org.openxmlformats.schemas.wordprocessingml.x2006.main.CTParaRPr paragraph) {
        try {
            return org.openxmlformats.schemas.wordprocessingml.x2006.main.CTRPr.Factory.parse(
                    paragraph.xmlText(new org.apache.xmlbeans.XmlOptions().setSaveOuter()
                            .setSaveSyntheticDocumentElement(new javax.xml.namespace.QName(DocxText.W, "rPr"))));
        } catch (org.apache.xmlbeans.XmlException e) {
            return null;
        }
    }

    /** Verbindet gleiche aufeinanderfolgende Werte einer Spalte senkrecht ({@code w:vMerge}). */
    private static void mergeEqual(CTTbl table, int column, int header, String[][] values) {
        int start = 0;
        for (int r = 1; r <= values.length; r++) {
            if (r < values.length && Objects.equals(values[r][column], values[start][column])) {
                continue;
            }
            if (r - start > 1) {
                for (int k = start; k < r; k++) {
                    CTRow row = table.getTrArray(header + k);
                    if (column >= row.sizeOfTcArray()) {
                        break;
                    }
                    CTTc cell = row.getTcArray(column);
                    CTTcPr pr = cell.isSetTcPr() ? cell.getTcPr() : cell.addNewTcPr();
                    var merge = pr.isSetVMerge() ? pr.getVMerge() : pr.addNewVMerge();
                    if (k == start) {
                        merge.setVal(STMerge.RESTART);
                    } else {
                        if (merge.isSetVal()) {
                            merge.unsetVal();
                        }
                        setCellText(cell, "");
                    }
                }
            }
            start = r;
        }
    }

    private static void fillFooter(CTTbl table, int footer, Map<String, Object> values, ValueFormatter formatter,
                                   BindingReport report) {
        if (footer == 0) {
            return;
        }
        List<CTP> paragraphs = new ArrayList<>();
        for (int r = table.sizeOfTrArray() - footer; r < table.sizeOfTrArray(); r++) {
            paragraphs.addAll(DocxText.paragraphs(table.getTrArray(r)));
        }
        var result = DocxText.replace(paragraphs, p -> {
            Object value = values.get(p.name());
            if (value == null) {
                return Optional.empty();
            }
            try {
                return Optional.of(formatter.format(value, p.format()));
            } catch (IllegalArgumentException e) {
                return Optional.empty();
            }
        });
        result.unresolved().forEach(p -> report.warn(tr("Platzhalter %s in der Fußzeile nicht ersetzt", p.text())));
    }
}
