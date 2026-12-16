package com.pptupdater.core.pptx;

import java.util.ArrayList;
import java.util.List;
import org.apache.poi.openxml4j.opc.PackageRelationship;
import org.apache.poi.xslf.usermodel.XSLFRelation;
import org.apache.poi.xslf.usermodel.XSLFShape;
import org.apache.poi.xslf.usermodel.XSLFSheet;
import org.apache.xmlbeans.XmlCursor;
import org.apache.xmlbeans.XmlObject;
import org.openxmlformats.schemas.drawingml.x2006.main.CTNonVisualDrawingProps;
import org.openxmlformats.schemas.drawingml.x2006.main.CTRegularTextRun;
import org.openxmlformats.schemas.drawingml.x2006.main.CTTextCharacterProperties;
import org.openxmlformats.schemas.drawingml.x2006.main.CTTextLineBreak;
import org.openxmlformats.schemas.drawingml.x2006.main.CTTextParagraph;

/** Bausteine für Text im XML: Absätze kopieren, Läufe teilen, Zeilenumbrüche, Links; Eigenschaften von Shapes. */
public final class TextXml {

    private TextXml() {
    }

    /** Fügt eine Kopie des Absatzes direkt dahinter ein und liefert sie. */
    public static CTTextParagraph copyAfter(CTTextParagraph paragraph) {
        return (CTTextParagraph) insertCopyAfter(paragraph, paragraph);
    }

    /** Entfernt einen Absatz. */
    public static void remove(XmlObject element) {
        try (XmlCursor c = element.newCursor()) {
            c.removeXml();
        }
    }

    /** Kopie von {@code source} direkt hinter {@code anchor}; liefert das neue Element. */
    private static XmlObject insertCopyAfter(XmlObject anchor, XmlObject source) {
        try (XmlCursor src = source.newCursor(); XmlCursor dst = anchor.newCursor()) {
            dst.toEndToken();
            dst.toNextToken();
            src.copyXml(dst);
            dst.toPrevSibling();
            return dst.getObject();
        }
    }

    /**
     * Teilt einen Lauf so, dass die Zeichen {@code [start, start + length)} einen eigenen Lauf mit derselben
     * Formatierung bilden, und liefert diesen.
     */
    public static CTRegularTextRun isolate(CTRegularTextRun run, int start, int length) {
        String text = run.getT() == null ? "" : run.getT();
        int end = Math.min(text.length(), start + length);
        CTRegularTextRun middle = run;
        if (end < text.length()) {
            CTRegularTextRun after = (CTRegularTextRun) insertCopyAfter(run, run);
            after.setT(text.substring(end));
        }
        if (start > 0) {
            middle = (CTRegularTextRun) insertCopyAfter(run, run);
            run.setT(text.substring(0, start));
        }
        middle.setT(text.substring(start, end));
        return middle;
    }

    /**
     * Wandelt Zeilenumbrüche ({@code \n}) in Läufen in echte Zeilenumbrüche ({@code a:br}) mit derselben
     * Formatierung um.
     *
     * @return Anzahl eingefügter Zeilenumbrüche
     */
    public static int splitLineBreaks(List<CTTextParagraph> paragraphs) {
        int count = 0;
        for (CTTextParagraph p : paragraphs) {
            for (CTRegularTextRun run : new ArrayList<>(p.getRList())) {
                String text = run.getT();
                if (text == null || text.indexOf('\n') < 0) {
                    continue;
                }
                String[] parts = text.replace("\r\n", "\n").split("\n", -1);
                run.setT(parts[0]);
                XmlObject anchor = run;
                for (int i = 1; i < parts.length; i++) {
                    CTTextLineBreak br = CTTextLineBreak.Factory.newInstance();
                    if (run.isSetRPr()) {
                        br.setRPr((CTTextCharacterProperties) run.getRPr().copy());
                    }
                    XmlObject placed = insertFragmentAfter(anchor, br, "br");
                    CTRegularTextRun next = (CTRegularTextRun) insertCopyAfter(placed, run);
                    next.setT(parts[i]);
                    anchor = next;
                    count++;
                }
            }
        }
        return count;
    }

    /** Fügt ein frei erzeugtes Element (Factory.newInstance) als {@code a:<name>} hinter {@code anchor} ein. */
    private static XmlObject insertFragmentAfter(XmlObject anchor, XmlObject fragment, String name) {
        try (XmlCursor dst = anchor.newCursor()) {
            dst.toEndToken();
            dst.toNextToken();
            dst.beginElement(new javax.xml.namespace.QName(ChartXml.DRAWING_NS, name));
            try (XmlCursor src = fragment.newCursor()) {
                if (src.toFirstChild()) {
                    do {
                        src.copyXml(dst);
                    } while (src.toNextSibling());
                }
            }
            dst.toParent();
            return dst.getObject();
        }
    }

    /** Setzt einen Hyperlink (externe Adresse) auf einen Lauf. */
    public static void link(XSLFSheet sheet, CTRegularTextRun run, String address) {
        PackageRelationship rel = sheet.getPackagePart().addExternalRelationship(address,
                XSLFRelation.HYPERLINK.getRelation());
        CTTextCharacterProperties rPr = run.isSetRPr() ? run.getRPr() : run.addNewRPr();
        if (rPr.isSetHlinkClick()) {
            rPr.unsetHlinkClick();
        }
        rPr.addNewHlinkClick().setId(rel.getId());
    }

    /** Nicht-visuelle Eigenschaften eines Shapes ({@code p:cNvPr}: Name, Alternativtext, ausgeblendet). */
    public static CTNonVisualDrawingProps cNvPr(XSLFShape shape) {
        XmlObject[] found = shape.getXmlObject().selectPath(
                "declare namespace p='http://schemas.openxmlformats.org/presentationml/2006/main' ./*/p:cNvPr");
        return found.length == 0 ? null : (CTNonVisualDrawingProps) found[0];
    }

    /** Klick-Hyperlink auf ein ganzes Shape. */
    public static void linkShape(XSLFShape shape, String address) {
        CTNonVisualDrawingProps props = cNvPr(shape);
        if (props == null) {
            return;
        }
        PackageRelationship rel = shape.getSheet().getPackagePart().addExternalRelationship(address,
                XSLFRelation.HYPERLINK.getRelation());
        if (props.isSetHlinkClick()) {
            props.unsetHlinkClick();
        }
        props.addNewHlinkClick().setId(rel.getId());
    }
}
