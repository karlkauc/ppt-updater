package com.pptupdater.core.xlsx;

import com.pptupdater.core.document.TargetIndex;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.poi.ss.SpreadsheetVersion;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.util.AreaReference;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFChart;
import org.apache.poi.xssf.usermodel.XSSFDrawing;
import org.apache.poi.xssf.usermodel.XSSFGraphicFrame;
import org.apache.poi.xssf.usermodel.XSSFName;
import org.apache.poi.xssf.usermodel.XSSFShape;
import org.apache.poi.xssf.usermodel.XSSFShapeGroup;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFTable;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.xmlbeans.XmlObject;

/**
 * Benannte Ziele einer Arbeitsmappe. Bei gleichem Namen gilt: Excel-Tabelle vor benanntem Bereich vor Objekt der
 * Zeichnungsebene vor Blatt. Benannte Bereiche zählen nur mit Gültigkeit „Arbeitsmappe“ und als zusammenhängender
 * Bereich auf einem Blatt (wie bei Excel als Datenquelle).
 */
public final class XlsxIndex implements TargetIndex<XlsxTarget> {

    private final List<Map<String, List<XlsxTarget>>> levels;

    private XlsxIndex(List<Map<String, List<XlsxTarget>>> levels) {
        this.levels = levels;
    }

    public static XlsxIndex of(XSSFWorkbook workbook) {
        Map<String, List<XlsxTarget>> tables = new LinkedHashMap<>();
        Map<String, List<XlsxTarget>> names = new LinkedHashMap<>();
        Map<String, List<XlsxTarget>> drawn = new LinkedHashMap<>();
        Map<String, List<XlsxTarget>> sheets = new LinkedHashMap<>();
        for (int s = 0; s < workbook.getNumberOfSheets(); s++) {
            XSSFSheet sheet = workbook.getSheetAt(s);
            for (XSSFTable table : sheet.getTables()) {
                var start = table.getStartCellReference();
                var end = table.getEndCellReference();
                add(tables, new XlsxTarget.Range(table.getName(), sheet,
                        new CellRangeAddress(start.getRow(), end.getRow(), start.getCol(), end.getCol()), table, null));
            }
            XSSFDrawing drawing = sheet.getDrawingPatriarch();
            if (drawing != null) {
                collect(drawing, drawing.getShapes(), sheet, drawn);
            }
            add(sheets, new XlsxTarget.Range(sheet.getSheetName(), sheet, usedRange(sheet), null, null));
        }
        for (XSSFName name : workbook.getAllNames()) {
            XlsxTarget.Range range = range(workbook, name);
            if (range != null) {
                add(names, range);
            }
        }
        return new XlsxIndex(List.of(tables, names, drawn, sheets));
    }

    /** Benannter Bereich als Ziel; {@code null}, wenn er nicht passt (Blattebene, intern, Formel, mehrteilig). */
    private static XlsxTarget.Range range(XSSFWorkbook workbook, XSSFName name) {
        String n = name.getNameName();
        if (n == null || n.startsWith("_xlnm.") || n.startsWith("_xlfn.") || name.isFunctionName() || name.isHidden()
                || name.getSheetIndex() >= 0) {
            return null;
        }
        String formula = name.getRefersToFormula();
        try {
            if (formula == null || !AreaReference.isContiguous(formula)) {
                return null;
            }
            AreaReference area = new AreaReference(formula, SpreadsheetVersion.EXCEL2007);
            String sheetName = area.getFirstCell().getSheetName();
            XSSFSheet sheet = sheetName == null ? null : workbook.getSheet(sheetName);
            if (sheet == null) {
                return null;
            }
            return new XlsxTarget.Range(n, sheet, new CellRangeAddress(area.getFirstCell().getRow(),
                    area.getLastCell().getRow(), area.getFirstCell().getCol(), area.getLastCell().getCol()), null, name);
        } catch (RuntimeException e) {
            return null; // keine Zellbezüge (Konstante, Formel, #BEZUG!)
        }
    }

    private static void collect(XSSFDrawing drawing, List<XSSFShape> shapes, XSSFSheet sheet,
                                Map<String, List<XlsxTarget>> map) {
        for (XSSFShape shape : shapes) {
            String name = shape.getShapeName();
            if (name != null && !name.isBlank()) {
                add(map, new XlsxTarget.Drawn(name, sheet, shape, chartOf(drawing, shape)));
            }
            if (shape instanceof XSSFShapeGroup group) {
                collect(drawing, drawing.getShapes(group), sheet, map);
            }
        }
    }

    /** Chart eines Grafikrahmens (über die Beziehung in {@code c:chart r:id}); {@code null}, wenn keiner. */
    static XSSFChart chartOf(XSSFDrawing drawing, XSSFShape shape) {
        if (!(shape instanceof XSSFGraphicFrame frame)) {
            return null;
        }
        XmlObject[] refs = frame.getCTGraphicalObjectFrame().selectPath(
                "declare namespace c='http://schemas.openxmlformats.org/drawingml/2006/chart' "
                        + "declare namespace r='http://schemas.openxmlformats.org/officeDocument/2006/relationships' "
                        + ".//c:chart/@r:id");
        if (refs.length == 0) {
            return null;
        }
        String id = refs[0].newCursor().getTextValue();
        return drawing.getRelationById(id) instanceof XSSFChart chart ? chart : null;
    }

    /** Benutzter Bereich eines Blatts; A1, wenn es leer ist. */
    static CellRangeAddress usedRange(XSSFSheet sheet) {
        int firstRow = Math.max(0, sheet.getFirstRowNum());
        int lastRow = Math.max(firstRow, sheet.getLastRowNum());
        int lastCol = 0;
        for (Row row : sheet) {
            lastCol = Math.max(lastCol, row.getLastCellNum() - 1);
        }
        return new CellRangeAddress(firstRow, lastRow, 0, Math.max(0, lastCol));
    }

    private static void add(Map<String, List<XlsxTarget>> map, XlsxTarget target) {
        map.computeIfAbsent(target.name(), k -> new ArrayList<>()).add(target);
    }

    @Override
    public List<XlsxTarget> find(String name) {
        for (Map<String, List<XlsxTarget>> level : levels) {
            List<XlsxTarget> found = level.get(name);
            if (found != null) {
                return List.copyOf(found);
            }
        }
        return List.of();
    }

    @Override
    public Set<String> names() {
        Set<String> all = new LinkedHashSet<>();
        levels.forEach(level -> all.addAll(level.keySet()));
        return all;
    }

    /** Alle Ziele in Rangfolge (je Name nur die gültige Art), für Anzeige und Kommandozeile. */
    public List<XlsxTarget> all() {
        List<XlsxTarget> all = new ArrayList<>();
        for (String name : names()) {
            all.addAll(find(name));
        }
        return all;
    }
}
