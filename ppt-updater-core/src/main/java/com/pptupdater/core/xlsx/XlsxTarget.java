package com.pptupdater.core.xlsx;

import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFChart;
import org.apache.poi.xssf.usermodel.XSSFClientAnchor;
import org.apache.poi.xssf.usermodel.XSSFGraphicFrame;
import org.apache.poi.xssf.usermodel.XSSFName;
import org.apache.poi.xssf.usermodel.XSSFPicture;
import org.apache.poi.xssf.usermodel.XSSFShape;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFSimpleShape;
import org.apache.poi.xssf.usermodel.XSSFTable;

/** Named target in an Excel workbook. */
public sealed interface XlsxTarget {

    /** Name by which the binding finds the target. */
    String name();

    XSSFSheet sheet();

    /** Kind for messages and display: table, range, sheet, chart, image, text or shape. */
    String kind();

    /** Location in the workbook, e.g. {@code Risk!B4:D9}. */
    String location();

    /** Number of the sheet (from 1). */
    default int sheetNumber() {
        return sheet().getWorkbook().getSheetIndex(sheet()) + 1;
    }

    /**
     * Cell range: Excel table, named range (Name Manager) or a whole sheet (used range).
     *
     * @param table       Excel table or {@code null}
     * @param definedName named range or {@code null}
     */
    record Range(String name, XSSFSheet sheet, CellRangeAddress area, XSSFTable table, XSSFName definedName)
            implements XlsxTarget {

        /** {@code true} for a whole sheet (neither table nor named range). */
        public boolean wholeSheet() {
            return table == null && definedName == null;
        }

        @Override
        public String kind() {
            return table != null ? "Tabelle" : definedName != null ? "Bereich" : "Blatt";
        }

        @Override
        public String location() {
            return wholeSheet() ? sheet.getSheetName() : sheet.getSheetName() + "!" + area.formatAsString();
        }
    }

    /**
     * Object of the drawing layer (name from the Selection Pane): chart, image or shape.
     *
     * @param chart chart of the graphic frame or {@code null}
     */
    record Drawn(String name, XSSFSheet sheet, XSSFShape shape, XSSFChart chart) implements XlsxTarget {

        @Override
        public String kind() {
            return switch (shape) {
                case XSSFGraphicFrame f when chart != null -> "Chart";
                case XSSFPicture p -> "Bild";
                case XSSFSimpleShape s -> "Text";
                default -> "Form";
            };
        }

        @Override
        public String location() {
            XSSFShape top = shape;
            while (top.getParent() != null) {
                top = top.getParent();
            }
            if (top.getAnchor() instanceof XSSFClientAnchor a) {
                return sheet.getSheetName() + "!" + new CellReference(a.getRow1(), a.getCol1()).formatAsString();
            }
            return sheet.getSheetName();
        }
    }
}
