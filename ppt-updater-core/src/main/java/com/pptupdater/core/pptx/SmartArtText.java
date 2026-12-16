package com.pptupdater.core.pptx;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import org.apache.poi.ooxml.POIXMLTypeLoader;
import org.apache.poi.openxml4j.exceptions.InvalidFormatException;
import org.apache.poi.openxml4j.opc.PackagePart;
import org.apache.poi.xslf.usermodel.XSLFDiagram;
import org.apache.poi.xslf.usermodel.XSLFShape;
import org.apache.xmlbeans.XmlCursor;
import org.apache.xmlbeans.XmlException;
import org.apache.xmlbeans.XmlObject;
import org.openxmlformats.schemas.drawingml.x2006.main.CTTextParagraph;

/**
 * Texte einer SmartArt-Grafik: Sie stehen im Datenmodell (was PowerPoint beim Bearbeiten neu anordnet) und in der
 * gespeicherten Zeichnung (was angezeigt wird). Beide werden gelesen, geändert und wieder geschrieben.
 */
public final class SmartArtText {

    private static final String REL_NS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";

    private SmartArtText() {
    }

    /** Absätze aus Datenmodell und Zeichnung; {@link #commit()} schreibt die Änderungen zurück. */
    public record Parts(List<CTTextParagraph> paragraphs, List<PackagePart> parts, List<XmlObject> documents) {

        public void commit() throws IOException {
            for (int i = 0; i < parts.size(); i++) {
                try (OutputStream out = parts.get(i).getOutputStream()) {
                    documents.get(i).save(out, POIXMLTypeLoader.DEFAULT_XML_OPTIONS);
                }
            }
        }
    }

    public static boolean isSmartArt(XSLFShape shape) {
        return shape instanceof XSLFDiagram;
    }

    public static Parts open(XSLFDiagram diagram) throws IOException {
        PackagePart slide = diagram.getSheet().getPackagePart();
        List<PackagePart> parts = new ArrayList<>();
        List<XmlObject> documents = new ArrayList<>();
        try {
            String dataId = attribute(diagram.getXmlObject(), "declare namespace dgm="
                    + "'http://schemas.openxmlformats.org/drawingml/2006/diagram' .//dgm:relIds", REL_NS, "dm");
            if (dataId == null) {
                throw new IOException("SmartArt ohne Datenmodell");
            }
            PackagePart data = slide.getRelatedPart(slide.getRelationship(dataId));
            XmlObject dataDoc;
            try (InputStream in = data.getInputStream()) {
                dataDoc = org.openxmlformats.schemas.drawingml.x2006.diagram.DataModelDocument.Factory.parse(in,
                        POIXMLTypeLoader.DEFAULT_XML_OPTIONS);
            }
            parts.add(data);
            documents.add(dataDoc);
            String drawingId = attribute(dataDoc, "declare namespace dsp="
                    + "'http://schemas.microsoft.com/office/drawing/2008/diagram' .//dsp:dataModelExt", null, "relId");
            if (drawingId != null && slide.getRelationship(drawingId) != null) {
                PackagePart drawing = slide.getRelatedPart(slide.getRelationship(drawingId));
                parts.add(drawing);
                try (InputStream in = drawing.getInputStream()) {
                    documents.add(com.microsoft.schemas.office.drawing.x2008.diagram.DrawingDocument.Factory.parse(in,
                            POIXMLTypeLoader.DEFAULT_XML_OPTIONS));
                }
            }
        } catch (InvalidFormatException | XmlException e) {
            throw new IOException(e.getMessage(), e);
        }
        List<CTTextParagraph> paragraphs = new ArrayList<>();
        documents.forEach(d -> paragraphs.addAll(TextReplacer.paragraphsIn(d)));
        return new Parts(paragraphs, parts, documents);
    }


    private static String attribute(XmlObject xml, String path, String namespace, String name) {
        XmlObject[] found = xml.selectPath(path);
        if (found.length == 0) {
            return null;
        }
        try (XmlCursor c = found[0].newCursor()) {
            return c.getAttributeText(new javax.xml.namespace.QName(namespace == null ? "" : namespace, name));
        }
    }
}
