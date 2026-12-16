package com.pptupdater.core.docx;

import static com.pptupdater.core.i18n.I18n.tr;

import java.util.List;
import org.apache.poi.ooxml.POIXMLDocumentPart;
import org.apache.poi.xwpf.usermodel.XWPFChart;
import org.apache.xmlbeans.XmlObject;
import org.openxmlformats.schemas.drawingml.x2006.main.CTBlip;
import org.openxmlformats.schemas.drawingml.x2006.main.CTNonVisualDrawingProps;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTBookmark;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTbl;

/**
 * Target in a Word template. It is found by the tag (or title) of a content control, the name of a
 * bookmark, the alternative text title of a table, the name or title of an image or chart or – for placeholders
 * in the whole document – the name {@value DocxIndex#DOCUMENT}.
 */
public sealed interface DocxTarget {

    /** Name by which the binding finds the target. */
    String name();

    /** Part of the document the target is in (main text, header or footer). */
    Part part();

    /** Kind for messages and display: text, bookmark, table, chart, image or document. */
    String kind();

    /** Location for messages, e.g. "Header 1". */
    default String location() {
        return "'" + name() + "' (" + part().label() + ")";
    }

    /**
     * Part of the document.
     *
     * @param part  POI part (for relations to images and charts)
     * @param root  XML of the part ({@code w:body} or {@code w:hdr}/{@code w:ftr})
     * @param label label for messages
     */
    record Part(POIXMLDocumentPart part, XmlObject root, String label) {
    }

    /** Content control with text ({@code w:sdt}). */
    record Control(String name, Part part, XmlObject sdt, XmlObject content) implements DocxTarget {
        @Override
        public String kind() {
            return "Text";
        }

        @Override
        public String location() {
            return tr("Inhaltssteuerelement %s", DocxTarget.super.location());
        }
    }

    /** Bookmark; text between {@code w:bookmarkStart} and {@code w:bookmarkEnd}. */
    record Bookmark(String name, Part part, CTBookmark start) implements DocxTarget {
        @Override
        public String kind() {
            return "Textmarke";
        }

        @Override
        public String location() {
            return tr("Textmarke %s", DocxTarget.super.location());
        }
    }

    /** Table (alternative text title or the only table of a content control). */
    record Table(String name, Part part, CTTbl table) implements DocxTarget {
        @Override
        public String kind() {
            return "Tabelle";
        }

        @Override
        public String location() {
            return tr("Tabelle %s", DocxTarget.super.location());
        }
    }

    /**
     * Image or chart in a drawing ({@code wp:inline} or {@code wp:anchor}).
     *
     * @param drawing {@code wp:inline}/{@code wp:anchor}
     * @param props   {@code wp:docPr} (name, title, alternative text)
     * @param chart   chart or {@code null}
     * @param blip    image reference or {@code null}
     */
    record Drawn(String name, Part part, XmlObject drawing, CTNonVisualDrawingProps props, XWPFChart chart,
                 CTBlip blip) implements DocxTarget {
        @Override
        public String kind() {
            return chart != null ? "Chart" : blip != null ? "Bild" : "Form";
        }
    }

    /** The whole document: main text, headers and footers (placeholders everywhere). */
    record Document(String name, List<Part> parts) implements DocxTarget {
        @Override
        public Part part() {
            return parts.getFirst();
        }

        @Override
        public String kind() {
            return "Dokument";
        }

        @Override
        public String location() {
            return tr("ganzes Dokument");
        }
    }
}
