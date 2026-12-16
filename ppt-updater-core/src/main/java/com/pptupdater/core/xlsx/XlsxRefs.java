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
 * Adjusts range references to a sheet when a table gains or loses rows: in formulas of all sheets,
 * in named ranges, in the conditional formatting of the sheet and in charts. When inserting, POI only moves
 * references to rows below; that a range such as {@code SUM(D2:D2)} grows with its last data row
 * is handled by this class.
 */
final class XlsxRefs {

    private XlsxRefs() {
    }

    /** New rows of a range; {@code null} if it stays unchanged. */
    @FunctionalInterface
    interface Rule {
        int[] apply(int firstRow, int lastRow);
    }

    /** Ranges that end at row {@code to} now end at {@code end} (Excel: insert whole rows). */
    static Rule endAt(int to, int end) {
        return (first, last) -> last == to ? new int[] {first, end} : null;
    }

    /** Ranges that start before {@code limit} and end in {@code limit..to} now end at {@code limit - 1}. */
    static Rule shrink(int limit, int to) {
        return (first, last) -> first < limit && last >= limit && last <= to ? new int[] {first, limit - 1} : null;
    }

    /** Moves references to rows from {@code from} on by {@code delta} (like POI for formulas). */
    static Rule move(int from, int delta) {
        return (first, last) -> last < from ? null
                : new int[] {first >= from ? first + delta : first, Math.max(first >= from ? first + delta : first,
                        last + delta)};
    }

    /** Applies a rule to formulas, names and conditional formatting. */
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

    /** Rewritten formula; {@code null} if it contains no affected reference or cannot be parsed. */
    private static String rewrite(String formula, XSSFEvaluationWorkbook evaluation, FormulaType type,
                                  int formulaSheet, int target, String targetName, Rule rule) {
        Ptg[] ptgs;
        try {
            ptgs = FormulaParser.parse(formula, evaluation, type, formulaSheet);
        } catch (RuntimeException e) {
            return null; // e.g. references to external workbooks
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

    /** Applies a rule to the cell references ({@code c:f}) of all charts of the workbook. */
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

    /** Changed chart reference; {@code null} if it is not affected or not a simple range. */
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
