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

/** Building blocks for text in the XML: copying paragraphs, splitting runs, line breaks, links; shape properties. */
public final class TextXml {

    private TextXml() {
    }

    /** Inserts a copy of the paragraph directly after it and returns it. */
    public static CTTextParagraph copyAfter(CTTextParagraph paragraph) {
        return (CTTextParagraph) insertCopyAfter(paragraph, paragraph);
    }

    /** Removes a paragraph. */
    public static void remove(XmlObject element) {
        try (XmlCursor c = element.newCursor()) {
            c.removeXml();
        }
    }

    /** Copy of {@code source} directly after {@code anchor}; returns the new element. */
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
     * Splits a run so that the characters {@code [start, start + length)} form a run of their own with the same
     * formatting, and returns it.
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
     * Converts line breaks ({@code \n}) in runs into real line breaks ({@code a:br}) with the same
     * formatting.
     *
     * @return number of line breaks inserted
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

    /** Inserts a freely created element (Factory.newInstance) as {@code a:<name>} after {@code anchor}. */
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

    /** Sets a hyperlink (external address) on a run. */
    public static void link(XSLFSheet sheet, CTRegularTextRun run, String address) {
        PackageRelationship rel = sheet.getPackagePart().addExternalRelationship(address,
                XSLFRelation.HYPERLINK.getRelation());
        CTTextCharacterProperties rPr = run.isSetRPr() ? run.getRPr() : run.addNewRPr();
        if (rPr.isSetHlinkClick()) {
            rPr.unsetHlinkClick();
        }
        rPr.addNewHlinkClick().setId(rel.getId());
    }

    /** Non-visual properties of a shape ({@code p:cNvPr}: name, alternative text, hidden). */
    public static CTNonVisualDrawingProps cNvPr(XSLFShape shape) {
        XmlObject[] found = shape.getXmlObject().selectPath(
                "declare namespace p='http://schemas.openxmlformats.org/presentationml/2006/main' ./*/p:cNvPr");
        return found.length == 0 ? null : (CTNonVisualDrawingProps) found[0];
    }

    /** Click hyperlink on a whole shape. */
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
