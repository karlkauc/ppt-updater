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

/** Benanntes Ziel in einer Excel-Arbeitsmappe. */
public sealed interface XlsxTarget {

    /** Name, über den das Binding das Ziel findet. */
    String name();

    XSSFSheet sheet();

    /** Art für Meldungen und Anzeige: Tabelle, Bereich, Blatt, Chart, Bild, Text oder Form. */
    String kind();

    /** Ort in der Arbeitsmappe, z. B. {@code Risiko!B4:D9}. */
    String location();

    /** Nummer des Blatts (ab 1). */
    default int sheetNumber() {
        return sheet().getWorkbook().getSheetIndex(sheet()) + 1;
    }

    /**
     * Zellbereich: Excel-Tabelle, benannter Bereich (Namensmanager) oder ein ganzes Blatt (benutzter Bereich).
     *
     * @param table       Excel-Tabelle oder {@code null}
     * @param definedName benannter Bereich oder {@code null}
     */
    record Range(String name, XSSFSheet sheet, CellRangeAddress area, XSSFTable table, XSSFName definedName)
            implements XlsxTarget {

        /** {@code true} für ein ganzes Blatt (weder Tabelle noch benannter Bereich). */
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
     * Objekt der Zeichnungsebene (Name aus dem Auswahlbereich): Chart, Bild oder Form.
     *
     * @param chart Chart des Grafikrahmens oder {@code null}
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
