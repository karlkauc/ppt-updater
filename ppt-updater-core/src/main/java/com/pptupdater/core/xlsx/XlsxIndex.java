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
 * Named targets of a workbook. With the same name: Excel table before named range before object of the
 * drawing layer before sheet. Named ranges only count with scope "workbook" and as a contiguous
 * range on one sheet (as with Excel as a data source).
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

    /** Named range as target; {@code null} if it does not fit (sheet scope, internal, formula, multi-part). */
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
            return null; // no cell references (constant, formula, #REF!)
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

    /** Chart of a graphic frame (via the relation in {@code c:chart r:id}); {@code null} if there is none. */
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

    /** Used range of a sheet; A1 if it is empty. */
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

    /** All targets in order of precedence (per name only the valid kind), for display and command line. */
    public List<XlsxTarget> all() {
        List<XlsxTarget> all = new ArrayList<>();
        for (String name : names()) {
            all.addAll(find(name));
        }
        return all;
    }
}
