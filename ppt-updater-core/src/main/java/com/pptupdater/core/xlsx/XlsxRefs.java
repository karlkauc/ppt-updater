package com.pptupdater.core.xlsx;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.apache.poi.ss.SpreadsheetVersion;
import org.apache.poi.ss.formula.FormulaParser;
import org.apache.poi.ss.formula.FormulaRenderer;
import org.apache.poi.ss.formula.FormulaType;
import org.apache.poi.ss.formula.ptg.Area3DPxg;
import org.apache.poi.ss.formula.ptg.AreaPtg;
import org.apache.poi.ss.formula.ptg.AreaPtgBase;
import org.apache.poi.ss.formula.ptg.Ptg;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.util.AreaReference;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFChart;
import org.apache.poi.xssf.usermodel.XSSFEvaluationWorkbook;
import org.apache.poi.xssf.usermodel.XSSFName;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.xmlbeans.XmlCursor;
import org.apache.xmlbeans.XmlObject;

/**
 * Passt Bereichsbezüge auf ein Blatt an, wenn eine Tabelle Zeilen bekommt oder verliert: in Formeln aller Blätter,
 * in benannten Bereichen, in der bedingten Formatierung des Blatts und in Charts. POI verschiebt beim Einfügen nur
 * Bezüge auf Zeilen unterhalb; dass ein Bereich wie {@code SUMME(D2:D2)} mit seiner letzten Datenzeile wächst,
 * erledigt diese Klasse.
 */
final class XlsxRefs {

    private XlsxRefs() {
    }

    /** Neue Zeilen eines Bereichs; {@code null}, wenn er unverändert bleibt. */
    @FunctionalInterface
    interface Rule {
        int[] apply(int firstRow, int lastRow);
    }

    /** Bereiche, die bei Zeile {@code to} enden, enden neu bei {@code end} (Excel: ganze Zeilen einfügen). */
    static Rule endAt(int to, int end) {
        return (first, last) -> last == to ? new int[] {first, end} : null;
    }

    /** Bereiche, die vor {@code limit} beginnen und in {@code limit..to} enden, enden neu bei {@code limit - 1}. */
    static Rule shrink(int limit, int to) {
        return (first, last) -> first < limit && last >= limit && last <= to ? new int[] {first, limit - 1} : null;
    }

    /** Bezüge auf Zeilen ab {@code from} um {@code delta} verschieben (wie POI bei Formeln). */
    static Rule move(int from, int delta) {
        return (first, last) -> last < from ? null
                : new int[] {first >= from ? first + delta : first, Math.max(first >= from ? first + delta : first,
                        last + delta)};
    }

    /** Wendet eine Regel auf Formeln, Namen und bedingte Formatierung an. */
    static int formulas(XSSFWorkbook workbook, XSSFSheet sheet, Rule rule) {
        XSSFEvaluationWorkbook evaluation = XSSFEvaluationWorkbook.create(workbook);
        int target = workbook.getSheetIndex(sheet);
        int changed = 0;
        for (int s = 0; s < workbook.getNumberOfSheets(); s++) {
            for (org.apache.poi.ss.usermodel.Row row : workbook.getSheetAt(s)) {
                for (org.apache.poi.ss.usermodel.Cell c : row) {
                    if (c.getCellType() != CellType.FORMULA) {
                        continue;
                    }
                    XSSFCell cell = (XSSFCell) c;
                    String formula = cell.getCellFormula();
                    String updated = rewrite(formula, evaluation, FormulaType.CELL, s, target, sheet.getSheetName(),
                            rule);
                    if (updated != null) {
                        cell.setCellFormula(updated);
                        changed++;
                    }
                }
            }
        }
        for (XSSFName name : workbook.getAllNames()) {
            String formula = name.getRefersToFormula();
            if (formula == null || name.isFunctionName()) {
                continue;
            }
            String updated = rewrite(formula, evaluation, FormulaType.NAMEDRANGE, name.getSheetIndex(), target,
                    sheet.getSheetName(), rule);
            if (updated != null) {
                name.setRefersToFormula(updated);
                changed++;
            }
        }
        var conditional = sheet.getSheetConditionalFormatting();
        for (int i = 0; i < conditional.getNumConditionalFormattings(); i++) {
            var formatting = conditional.getConditionalFormattingAt(i);
            CellRangeAddress[] ranges = formatting.getFormattingRanges();
            boolean any = false;
            for (int r = 0; r < ranges.length; r++) {
                int[] rows = rule.apply(ranges[r].getFirstRow(), ranges[r].getLastRow());
                if (rows != null) {
                    ranges[r] = new CellRangeAddress(rows[0], rows[1], ranges[r].getFirstColumn(),
                            ranges[r].getLastColumn());
                    any = true;
                }
            }
            if (any) {
                formatting.setFormattingRanges(ranges);
                changed++;
            }
        }
        return changed;
    }

    /** Neu geschriebene Formel; {@code null}, wenn sie keinen betroffenen Bezug enthält oder nicht lesbar ist. */
    private static String rewrite(String formula, XSSFEvaluationWorkbook evaluation, FormulaType type,
                                  int formulaSheet, int target, String targetName, Rule rule) {
        Ptg[] ptgs;
        try {
            ptgs = FormulaParser.parse(formula, evaluation, type, formulaSheet);
        } catch (RuntimeException e) {
            return null; // z. B. Bezüge auf externe Mappen
        }
        boolean changed = false;
        for (Ptg ptg : ptgs) {
            if (!(ptg instanceof AreaPtgBase area)) {
                continue;
            }
            boolean onTarget = ptg instanceof Area3DPxg p3 ? Objects.equals(p3.getSheetName(), targetName)
                    && p3.getExternalWorkbookNumber() < 1
                    : ptg instanceof AreaPtg && formulaSheet == target;
            if (!onTarget || area.getLastRow() >= SpreadsheetVersion.EXCEL2007.getLastRowIndex()) {
                continue;
            }
            int[] rows = rule.apply(area.getFirstRow(), area.getLastRow());
            if (rows != null) {
                area.setFirstRow(rows[0]);
                area.setLastRow(rows[1]);
                changed = true;
            }
        }
        return changed ? FormulaRenderer.toFormulaString(evaluation, ptgs) : null;
    }

    /** Wendet eine Regel auf die Zellbezüge ({@code c:f}) aller Charts der Arbeitsmappe an. */
    static int charts(XSSFWorkbook workbook, XSSFSheet sheet, Rule rule) {
        int changed = 0;
        for (XSSFChart chart : allCharts(workbook)) {
            for (XmlObject f : chart.getCTChartSpace().selectPath(
                    "declare namespace c='http://schemas.openxmlformats.org/drawingml/2006/chart' .//c:f")) {
                try (XmlCursor cursor = f.newCursor()) {
                    String updated = chartRef(cursor.getTextValue(), sheet.getSheetName(), rule);
                    if (updated != null) {
                        cursor.setTextValue(updated);
                        changed++;
                    }
                }
            }
        }
        return changed;
    }

    static List<XSSFChart> allCharts(XSSFWorkbook workbook) {
        List<XSSFChart> charts = new ArrayList<>();
        for (int s = 0; s < workbook.getNumberOfSheets(); s++) {
            var drawing = workbook.getSheetAt(s).getDrawingPatriarch();
            if (drawing != null) {
                charts.addAll(drawing.getCharts());
            }
        }
        return charts;
    }

    /** Geänderter Chart-Bezug; {@code null}, wenn er nicht betroffen oder kein einfacher Bereich ist. */
    static String chartRef(String formula, String sheetName, Rule rule) {
        if (formula == null || formula.isBlank()) {
            return null;
        }
        AreaReference area;
        try {
            if (!AreaReference.isContiguous(formula.strip())) {
                return null;
            }
            area = new AreaReference(formula.strip(), SpreadsheetVersion.EXCEL2007);
        } catch (RuntimeException e) {
            return null;
        }
        CellReference first = area.getFirstCell();
        CellReference last = area.getLastCell();
        if (!Objects.equals(first.getSheetName(), sheetName)) {
            return null;
        }
        int[] rows = rule.apply(first.getRow(), last.getRow());
        if (rows == null) {
            return null;
        }
        if (rows[0] == rows[1] && first.getCol() == last.getCol()) {
            return new CellReference(sheetName, rows[0], first.getCol(), true, true).formatAsString();
        }
        return new CellRangeAddress(rows[0], rows[1], first.getCol(), last.getCol()).formatAsString(sheetName, true);
    }
}
