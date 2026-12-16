package com.pptupdater.core.pptx;

import com.pptupdater.core.config.StyleRule;
import java.util.List;
import org.apache.xmlbeans.XmlObject;
import org.apache.poi.xslf.usermodel.XSLFTable;
import org.openxmlformats.schemas.drawingml.x2006.main.CTRegularTextRun;
import org.openxmlformats.schemas.drawingml.x2006.main.CTTable;
import org.openxmlformats.schemas.drawingml.x2006.main.CTTableCell;
import org.openxmlformats.schemas.drawingml.x2006.main.CTTableRow;
import org.openxmlformats.schemas.drawingml.x2006.main.CTTextBody;
import org.openxmlformats.schemas.drawingml.x2006.main.CTTextCharacterProperties;
import org.openxmlformats.schemas.drawingml.x2006.main.CTTextParagraph;
import org.openxmlformats.schemas.drawingml.x2006.main.CTTextParagraphProperties;
import org.openxmlformats.schemas.presentationml.x2006.main.CTGraphicalObjectFrame;

/**
 * Bearbeitet eine Tabelle direkt im XML ({@code a:tbl}). Die Tabellen-Objekte von POI
 * halten Zeilen und Zellen zwischengespeichert und werden nach strukturellen Änderungen
 * ungültig; darum wird nach dem Bearbeiten nur noch das XML verwendet.
 */
public final class TableXml {

    private TableXml() {
    }

    public static CTTable table(XSLFTable table) {
        return table.getCTTable();
    }

    public static int columnCount(CTTable table) {
        return table.getTblGrid().sizeOfGridColArray();
    }

    public static List<CTTableRow> rows(CTTable table) {
        return table.getTrList();
    }

    /** Hängt eine Kopie der Zeile (mit Formatierung und Höhe) an das Tabellenende an. */
    public static CTTableRow appendCopy(CTTable table, CTTableRow template) {
        CTTableRow copy = (CTTableRow) template.copy();
        CTTableRow added = table.addNewTr();
        added.set(copy);
        return added;
    }

    /** Fügt eine Kopie der Zeile an der Position ein (vor der bisherigen Zeile dort, z. B. vor Fußzeilen). */
    public static CTTableRow insertCopy(CTTable table, CTTableRow template, int index) {
        CTTableRow added = table.insertNewTr(index);
        added.set(template.copy());
        return added;
    }

    /**
     * Passt die Spaltenzahl an: kopiert die letzte Spalte (Breite und Zellen jeder Zeile) bzw. entfernt Spalten
     * von hinten. Die Gesamtbreite bleibt, die Spalten werden anteilig verkleinert bzw. vergrößert.
     */
    public static void setColumnCount(XSLFTable xslf, int count) {
        CTTable table = table(xslf);
        var grid = table.getTblGrid();
        long total = 0;
        for (var col : grid.getGridColList()) {
            total += col.getW() instanceof Number n ? n.longValue() : Long.parseLong(col.getW().toString());
        }
        while (grid.sizeOfGridColArray() < count) {
            XmlObject lastCol = grid.getGridColArray(grid.sizeOfGridColArray() - 1).copy();
            grid.addNewGridCol().set(lastCol);
            for (CTTableRow row : rows(table)) {
                XmlObject lastCell = row.getTcArray(row.sizeOfTcArray() - 1).copy();
                row.addNewTc().set(lastCell);
            }
        }
        while (grid.sizeOfGridColArray() > count && grid.sizeOfGridColArray() > 1) {
            grid.removeGridCol(grid.sizeOfGridColArray() - 1);
            for (CTTableRow row : rows(table)) {
                row.removeTc(row.sizeOfTcArray() - 1);
            }
        }
        long now = 0;
        for (var col : grid.getGridColList()) {
            now += col.getW() instanceof Number n ? n.longValue() : Long.parseLong(col.getW().toString());
        }
        if (now > 0 && total > 0 && now != total) {
            for (var col : grid.getGridColList()) {
                long w = col.getW() instanceof Number n ? n.longValue() : Long.parseLong(col.getW().toString());
                col.setW(Math.max(1, w * total / now));
            }
        }
    }

    /**
     * Verbindet in einer Spalte untereinanderliegende Zellen mit gleichem, nicht leerem Text
     * ({@code rowSpan}/{@code vMerge}); nur die erste Zelle einer Gruppe zeigt den Text.
     *
     * @return Anzahl verbundener Gruppen
     */
    public static int mergeEqual(CTTable table, int column, int fromRow, int toRow) {
        List<CTTableRow> rows = rows(table);
        for (int r = fromRow; r < toRow; r++) {
            CTTableCell cell = rows.get(r).getTcArray(column);
            if (cell.isSetRowSpan()) {
                cell.unsetRowSpan();
            }
            if (cell.isSetVMerge()) {
                cell.unsetVMerge();
            }
        }
        int groups = 0;
        int start = fromRow;
        while (start < toRow) {
            String text = cellText(rows.get(start).getTcArray(column));
            int end = start + 1;
            while (end < toRow && !text.isEmpty() && text.equals(cellText(rows.get(end).getTcArray(column)))) {
                end++;
            }
            if (end - start > 1) {
                rows.get(start).getTcArray(column).setRowSpan(end - start);
                for (int r = start + 1; r < end; r++) {
                    rows.get(r).getTcArray(column).setVMerge(true);
                }
                groups++;
            }
            start = end;
        }
        return groups;
    }

    public static void removeRow(CTTable table, int index) {
        table.removeTr(index);
    }

    /**
     * Setzt den Text einer Zelle. Absatz- und Zeichenformat des ersten Absatzes bzw. ersten
     * Runs bleiben erhalten; weitere Absätze und Runs entfallen.
     */
    public static void setCellText(CTTableCell cell, String text) {
        CTTextBody body = cell.isSetTxBody() ? cell.getTxBody() : newBody(cell);

        CTTextParagraphProperties pPr = null;
        CTTextCharacterProperties rPr = null;
        if (body.sizeOfPArray() > 0) {
            CTTextParagraph first = body.getPArray(0);
            if (first.isSetPPr()) {
                pPr = (CTTextParagraphProperties) first.getPPr().copy();
            }
            if (first.sizeOfRArray() > 0 && first.getRArray(0).isSetRPr()) {
                rPr = (CTTextCharacterProperties) first.getRArray(0).getRPr().copy();
            } else if (first.isSetEndParaRPr()) {
                rPr = (CTTextCharacterProperties) first.getEndParaRPr().copy();
            }
        }
        while (body.sizeOfPArray() > 0) {
            body.removeP(0);
        }

        CTTextParagraph p = body.addNewP();
        if (pPr != null) {
            p.setPPr(pPr);
        }
        if (text != null && !text.isEmpty()) {
            CTRegularTextRun r = p.addNewR();
            if (rPr != null) {
                r.setRPr(rPr);
            }
            r.setT(text);
        }
        // Zeichenformat am Absatzende hält Schriftgröße und Zeilenhöhe auch bei leeren Zellen
        if (rPr != null) {
            p.setEndParaRPr(rPr);
        }
    }

    /**
     * Bedingte Formatierung einer Zelle: Schriftfarbe und Fett für alle Runs, Hintergrundfarbe der Zelle.
     *
     * @param color Schriftfarbe RRGGBB oder {@code null}
     * @param fill  Hintergrund RRGGBB oder {@code null}
     */
    public static void applyStyle(CTTableCell cell, String color, String fill, boolean bold) {
        applyStyle(cell, color, fill, bold, false);
    }

    /** Wie oben, zusätzlich kursiv. */
    public static void applyStyle(CTTableCell cell, String color, String fill, boolean bold, boolean italic) {
        if (cell.isSetTxBody() && (color != null || bold || italic)) {
            for (CTTextParagraph p : cell.getTxBody().getPList()) {
                for (CTRegularTextRun r : p.getRList()) {
                    style(r.isSetRPr() ? r.getRPr() : r.addNewRPr(), color, bold, italic);
                }
                if (p.isSetEndParaRPr()) {
                    style(p.getEndParaRPr(), color, bold, italic);
                }
            }
        }
        if (fill != null) {
            var tcPr = cell.isSetTcPr() ? cell.getTcPr() : cell.addNewTcPr();
            if (tcPr.isSetNoFill()) {
                tcPr.unsetNoFill();
            }
            if (tcPr.isSetSolidFill()) {
                tcPr.unsetSolidFill();
            }
            if (tcPr.isSetGradFill()) {
                tcPr.unsetGradFill();
            }
            if (tcPr.isSetPattFill()) {
                tcPr.unsetPattFill();
            }
            if (tcPr.isSetBlipFill()) {
                tcPr.unsetBlipFill();
            }
            if (tcPr.isSetGrpFill()) {
                tcPr.unsetGrpFill();
            }
            tcPr.addNewSolidFill().addNewSrgbClr().setVal(StyleRule.rgb(fill));
        }
    }

    /** Schriftfarbe, fett und kursiv eines Laufs setzen (auch für Texte in Formen). */
    public static void style(CTTextCharacterProperties rPr, String color, boolean bold, boolean italic) {
        if (bold) {
            rPr.setB(true);
        }
        if (italic) {
            rPr.setI(true);
        }
        if (color != null) {
            if (rPr.isSetNoFill()) {
                rPr.unsetNoFill();
            }
            if (rPr.isSetSolidFill()) {
                rPr.unsetSolidFill();
            }
            if (rPr.isSetGradFill()) {
                rPr.unsetGradFill();
            }
            if (rPr.isSetPattFill()) {
                rPr.unsetPattFill();
            }
            if (rPr.isSetBlipFill()) {
                rPr.unsetBlipFill();
            }
            if (rPr.isSetGrpFill()) {
                rPr.unsetGrpFill();
            }
            rPr.addNewSolidFill().addNewSrgbClr().setVal(StyleRule.rgb(color));
        }
    }

    /** Text einer Zelle (alle Absätze, durch Zeilenumbruch getrennt). */
    public static String cellText(CTTableCell cell) {
        if (!cell.isSetTxBody()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (CTTextParagraph p : cell.getTxBody().getPList()) {
            if (!sb.isEmpty()) {
                sb.append('\n');
            }
            for (CTRegularTextRun r : p.getRList()) {
                sb.append(r.getT());
            }
        }
        return sb.toString();
    }

    /** true, wenn die Zeile verbundene Zellen enthält. */
    public static boolean hasMergedCells(CTTableRow row) {
        for (CTTableCell c : row.getTcList()) {
            if (c.isSetGridSpan() && c.getGridSpan() > 1 || c.isSetRowSpan() && c.getRowSpan() > 1
                    || c.isSetHMerge() && c.getHMerge() || c.isSetVMerge() && c.getVMerge()) {
                return true;
            }
        }
        return false;
    }

    /** Passt die Höhe des Rahmens an die Summe der Zeilenhöhen an, damit die Auswahl in PowerPoint stimmt. */
    public static void updateFrameHeight(XSLFTable table) {
        long height = 0;
        for (CTTableRow row : rows(table(table))) {
            height += row.getH() instanceof Number n ? n.longValue() : Long.parseLong(row.getH().toString());
        }
        CTGraphicalObjectFrame frame = (CTGraphicalObjectFrame) table.getXmlObject();
        if (frame.getXfrm() != null && frame.getXfrm().getExt() != null) {
            frame.getXfrm().getExt().setCy(height);
        }
    }

    private static CTTextBody newBody(CTTableCell cell) {
        CTTextBody body = cell.addNewTxBody();
        body.addNewBodyPr();
        body.addNewLstStyle();
        return body;
    }
}
