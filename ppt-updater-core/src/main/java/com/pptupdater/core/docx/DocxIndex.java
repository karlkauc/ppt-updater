package com.pptupdater.core.docx;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.document.TargetIndex;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.poi.ooxml.POIXMLDocumentPart;
import org.apache.poi.xwpf.usermodel.XWPFChart;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFFooter;
import org.apache.poi.xwpf.usermodel.XWPFHeader;
import org.apache.xmlbeans.XmlCursor;
import org.apache.xmlbeans.XmlObject;
import org.openxmlformats.schemas.drawingml.x2006.main.CTBlip;
import org.openxmlformats.schemas.drawingml.x2006.main.CTNonVisualDrawingProps;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTBookmark;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTbl;

/**
 * Ziele einer Word-Vorlage nach Namen. Gilt ein Name mehrfach, gewinnt die erste Art in dieser Reihenfolge:
 * Tag eines Inhaltssteuerelements, Textmarke, Alternativtext-Titel einer Tabelle, Name eines Bilds oder Charts, Titel
 * eines Inhaltssteuerelements oder Bilds, {@value #DOCUMENT}. Ein Inhaltssteuerelement, das genau eine Tabelle oder nur
 * ein Bild bzw. einen Chart enthält, ist eine Tabelle bzw. ein Bild oder Chart.
 */
public final class DocxIndex implements TargetIndex<DocxTarget> {

    /** Name des Ziels „ganzes Dokument“ (Platzhalter im Haupttext, in Kopf- und Fußzeilen). */
    public static final String DOCUMENT = "document";

    private static final String WP = "http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing";
    private static final String DECLARE = DocxText.DECLARE + "declare namespace wp='" + WP + "' "
            + "declare namespace a='http://schemas.openxmlformats.org/drawingml/2006/main' "
            + "declare namespace c='http://schemas.openxmlformats.org/drawingml/2006/chart' "
            + "declare namespace r='http://schemas.openxmlformats.org/officeDocument/2006/relationships' ";

    private final List<Map<String, List<DocxTarget>>> levels;

    private DocxIndex(List<Map<String, List<DocxTarget>>> levels) {
        this.levels = levels;
    }

    /** Teile des Dokuments: Haupttext, Kopf- und Fußzeilen. */
    static List<DocxTarget.Part> parts(XWPFDocument document) {
        List<DocxTarget.Part> parts = new ArrayList<>();
        parts.add(new DocxTarget.Part(document, document.getDocument().getBody(), tr("Haupttext")));
        int n = 1;
        for (XWPFHeader header : document.getHeaderList()) {
            parts.add(new DocxTarget.Part(header, header._getHdrFtr(), tr("Kopfzeile %d", n++)));
        }
        n = 1;
        for (XWPFFooter footer : document.getFooterList()) {
            parts.add(new DocxTarget.Part(footer, footer._getHdrFtr(), tr("Fußzeile %d", n++)));
        }
        return parts;
    }

    public static DocxIndex of(XWPFDocument document) {
        Map<String, List<DocxTarget>> tags = new LinkedHashMap<>();
        Map<String, List<DocxTarget>> bookmarks = new LinkedHashMap<>();
        Map<String, List<DocxTarget>> tables = new LinkedHashMap<>();
        Map<String, List<DocxTarget>> drawnNames = new LinkedHashMap<>();
        Map<String, List<DocxTarget>> titles = new LinkedHashMap<>();
        List<DocxTarget.Part> parts = parts(document);
        for (DocxTarget.Part part : parts) {
            XmlObject root = part.root();
            for (XmlObject sdt : root.selectPath(DECLARE + ".//w:sdt")) {
                String tag = attribute(sdt, "./w:sdtPr/w:tag");
                String alias = attribute(sdt, "./w:sdtPr/w:alias");
                XmlObject[] content = sdt.selectPath(DECLARE + "./w:sdtContent");
                if (content.length == 0) {
                    continue;
                }
                for (String name : new String[] {tag, alias}) {
                    if (name == null || name.isBlank()) {
                        continue;
                    }
                    DocxTarget target = control(name, part, sdt, content[0]);
                    add(name.equals(tag) ? tags : titles, target);
                    if (tag != null && tag.equals(alias)) {
                        break;
                    }
                }
            }
            for (XmlObject o : root.selectPath(DECLARE + ".//w:bookmarkStart")) {
                CTBookmark start = (CTBookmark) o;
                String name = start.getName();
                // _GoBack, _Toc…, _Ref… legt Word selbst an
                if (name != null && !name.isBlank() && !name.startsWith("_")) {
                    add(bookmarks, new DocxTarget.Bookmark(name, part, start));
                }
            }
            for (XmlObject o : root.selectPath(DECLARE + ".//w:tbl")) {
                CTTbl table = (CTTbl) o;
                if (table.getTblPr() != null && table.getTblPr().getTblCaption() != null) {
                    String caption = table.getTblPr().getTblCaption().getVal();
                    if (caption != null && !caption.isBlank()) {
                        add(tables, new DocxTarget.Table(caption, part, table));
                    }
                }
            }
            for (XmlObject drawing : drawings(root)) {
                DocxTarget.Drawn d = drawn(null, part, drawing);
                if (d == null) {
                    continue;
                }
                String name = d.props().getName();
                String title = d.props().getTitle();
                if (name != null && !name.isBlank()) {
                    add(drawnNames, d);
                }
                if (title != null && !title.isBlank() && !title.equals(name)) {
                    add(titles, drawn(title, part, drawing));
                }
            }
        }
        Map<String, List<DocxTarget>> whole = new LinkedHashMap<>();
        add(whole, new DocxTarget.Document(DOCUMENT, parts));
        return new DocxIndex(List.of(tags, bookmarks, tables, drawnNames, titles, whole));
    }

    /** Inhaltssteuerelement: mit genau einer Tabelle eine Tabelle, nur mit einer Zeichnung ein Bild/Chart. */
    private static DocxTarget control(String name, DocxTarget.Part part, XmlObject sdt, XmlObject content) {
        XmlObject[] tables = content.selectPath(DECLARE + ".//w:tbl");
        if (tables.length == 1) {
            return new DocxTarget.Table(name, part, (CTTbl) tables[0]);
        }
        List<XmlObject> drawings = drawings(content);
        if (drawings.size() == 1 && DocxText.paragraphs(content).stream().map(DocxText::texts)
                .flatMap(List::stream).allMatch(t -> t.getStringValue().isBlank())) {
            DocxTarget.Drawn d = drawn(name, part, drawings.getFirst());
            if (d != null && (d.chart() != null || d.blip() != null)) {
                return d;
            }
        }
        return new DocxTarget.Control(name, part, sdt, content);
    }

    private static List<XmlObject> drawings(XmlObject root) {
        List<XmlObject> all = new ArrayList<>(List.of(root.selectPath(DECLARE + ".//wp:inline")));
        all.addAll(List.of(root.selectPath(DECLARE + ".//wp:anchor")));
        return all;
    }

    /** Bild oder Chart einer Zeichnung; {@code null}, wenn sie keine Eigenschaften hat. */
    private static DocxTarget.Drawn drawn(String name, DocxTarget.Part part, XmlObject drawing) {
        XmlObject[] props = drawing.selectPath(DECLARE + "./wp:docPr");
        if (props.length == 0) {
            return null;
        }
        CTNonVisualDrawingProps docPr = (CTNonVisualDrawingProps) props[0];
        XWPFChart chart = null;
        for (XmlObject c : drawing.selectPath(DECLARE + ".//c:chart")) {
            String id = attribute(c, "@r:id");
            POIXMLDocumentPart related = id == null ? null : part.part().getRelationById(id);
            if (related instanceof XWPFChart x) {
                chart = x;
            }
        }
        XmlObject[] blips = drawing.selectPath(DECLARE + ".//a:blip");
        CTBlip blip = chart == null && blips.length > 0 ? (CTBlip) blips[0] : null;
        return new DocxTarget.Drawn(name != null ? name : docPr.getName(), part, drawing, docPr, chart, blip);
    }

    private static String attribute(XmlObject parent, String path) {
        XmlObject[] found = parent.selectPath(DECLARE + path);
        if (found.length == 0) {
            return null;
        }
        if (path.startsWith("@")) {
            try (XmlCursor c = found[0].newCursor()) {
                return c.getTextValue();
            }
        }
        try (XmlCursor c = found[0].newCursor()) {
            return c.getAttributeText(new javax.xml.namespace.QName(DocxText.W, "val"));
        }
    }

    private static void add(Map<String, List<DocxTarget>> map, DocxTarget target) {
        map.computeIfAbsent(target.name(), k -> new ArrayList<>()).add(target);
    }

    @Override
    public List<DocxTarget> find(String name) {
        for (Map<String, List<DocxTarget>> level : levels) {
            List<DocxTarget> found = level.get(name);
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
    public List<DocxTarget> all() {
        List<DocxTarget> all = new ArrayList<>();
        for (String name : names()) {
            all.addAll(find(name));
        }
        return all;
    }
}
