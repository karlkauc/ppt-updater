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
 * Ziel in einer Word-Vorlage. Gefunden wird über den Tag (oder Titel) eines Inhaltssteuerelements, den Namen einer
 * Textmarke, den Alternativtext-Titel einer Tabelle, den Namen oder Titel eines Bilds bzw. Charts oder – für Platzhalter
 * im ganzen Dokument – den Namen {@value DocxIndex#DOCUMENT}.
 */
public sealed interface DocxTarget {

    /** Name, über den das Binding das Ziel findet. */
    String name();

    /** Teil des Dokuments, in dem das Ziel steht (Haupttext, Kopf- oder Fußzeile). */
    Part part();

    /** Art für Meldungen und Anzeige: Text, Textmarke, Tabelle, Chart, Bild oder Dokument. */
    String kind();

    /** Ort für Meldungen, z. B. „Kopfzeile 1“. */
    default String location() {
        return "'" + name() + "' (" + part().label() + ")";
    }

    /**
     * Teil des Dokuments.
     *
     * @param part  POI-Teil (für Beziehungen zu Bildern und Charts)
     * @param root  XML des Teils ({@code w:body} bzw. {@code w:hdr}/{@code w:ftr})
     * @param label Bezeichnung für Meldungen
     */
    record Part(POIXMLDocumentPart part, XmlObject root, String label) {
    }

    /** Inhaltssteuerelement mit Text ({@code w:sdt}). */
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

    /** Textmarke; Text zwischen {@code w:bookmarkStart} und {@code w:bookmarkEnd}. */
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

    /** Tabelle (Alternativtext-Titel oder einzige Tabelle eines Inhaltssteuerelements). */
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
     * Bild oder Chart in einer Zeichnung ({@code wp:inline} oder {@code wp:anchor}).
     *
     * @param drawing {@code wp:inline}/{@code wp:anchor}
     * @param props   {@code wp:docPr} (Name, Titel, Alternativtext)
     * @param chart   Chart oder {@code null}
     * @param blip    Bildverweis oder {@code null}
     */
    record Drawn(String name, Part part, XmlObject drawing, CTNonVisualDrawingProps props, XWPFChart chart,
                 CTBlip blip) implements DocxTarget {
        @Override
        public String kind() {
            return chart != null ? "Chart" : blip != null ? "Bild" : "Form";
        }
    }

    /** Das ganze Dokument: Haupttext, Kopf- und Fußzeilen (Platzhalter überall). */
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
