package com.pptupdater.core.pptx;

import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFSlide;
import org.apache.poi.xslf.usermodel.XSLFSlideLayout;
import org.apache.poi.xslf.usermodel.XSLFSlideMaster;
import org.apache.poi.xslf.usermodel.XSLFTextShape;
import org.openxmlformats.schemas.drawingml.x2006.main.CTTextBody;
import org.openxmlformats.schemas.presentationml.x2006.main.CTShape;

/**
 * Kopiert Folien – innerhalb einer Präsentation (Folie je Datenzeile) oder aus einer anderen Datei (Anhang).
 * Formen, Bilder, Tabellen und Charts (mit eigener Arbeitsmappe) werden über POIs {@code importContent}
 * übernommen, ebenso Hintergrund, Ausblenden und Sprechernotizen.
 */
public final class SlideCopies {

    private SlideCopies() {
    }

    /** Kopie der Folie mit demselben Layout, am Ende angefügt (Position danach selbst setzen). */
    public static XSLFSlide copy(XMLSlideShow show, XSLFSlide source) {
        XSLFSlide copy = show.createSlide(source.getSlideLayout());
        fill(show, copy, source);
        return copy;
    }

    /**
     * Folie aus einer anderen Präsentation am Ende anhängen. Das Layout wird nach Namen im Folienmaster der
     * Zielpräsentation gesucht, sonst gilt das erste Layout.
     */
    public static XSLFSlide append(XMLSlideShow show, XSLFSlide source) {
        XSLFSlideLayout layout = layout(show, source.getSlideLayout() == null ? null
                : source.getSlideLayout().getName());
        XSLFSlide copy = show.createSlide(layout);
        fill(show, copy, source);
        return copy;
    }

    private static void fill(XMLSlideShow show, XSLFSlide copy, XSLFSlide source) {
        copy.importContent(source);
        restoreLineBreaks(copy);
        if (source.isHidden()) {
            copy.setHidden(true);
        }
        XSLFTextShape from = source.getNotes() == null ? null : notesBody(source.getNotes());
        if (from != null) {
            XSLFTextShape to = notesBody(show.getNotesSlide(copy));
            if (to != null && from.getXmlObject() instanceof CTShape f && to.getXmlObject() instanceof CTShape t
                    && f.getTxBody() != null) {
                t.setTxBody((CTTextBody) f.getTxBody().copy());
            }
        }
    }

    /** Textplatzhalter der Sprechernotizen, sonst {@code null}. */
    private static XSLFTextShape notesBody(org.apache.poi.xslf.usermodel.XSLFNotes notes) {
        for (var shape : notes.getShapes()) {
            if (shape instanceof XSLFTextShape t && t.getPlaceholderDetails() != null
                    && t.getPlaceholderDetails().getPlaceholder() == org.apache.poi.sl.usermodel.Placeholder.BODY) {
                return t;
            }
        }
        return null;
    }

    private static XSLFSlideLayout layout(XMLSlideShow show, String name) {
        for (XSLFSlideMaster master : show.getSlideMasters()) {
            for (XSLFSlideLayout layout : master.getSlideLayouts()) {
                if (name != null && name.equals(layout.getName())) {
                    return layout;
                }
            }
        }
        return show.getSlideMasters().getFirst().getSlideLayouts()[0];
    }

    private static final String DRAWING_NS = "http://schemas.openxmlformats.org/drawingml/2006/main";

    /**
     * POI macht beim Kopieren aus Zeilenumbrüchen ({@code a:br}) Textläufe ohne Text ({@code a:r} ohne {@code a:t})
     * und aus Feldern ({@code a:fld}, z. B. Foliennummer) Textläufe mit Feld-Attributen; PowerPoint meldet beides als
     * fehlerhaft. Solche Läufe werden wieder zu Zeilenumbrüchen bzw. Feldern.
     */
    static void restoreLineBreaks(XSLFSlide slide) {
        var runs = slide.getXmlObject().selectPath("declare namespace a='" + DRAWING_NS + "' .//a:r");
        for (var run : runs) {
            try (var cursor = run.newCursor()) {
                if (cursor.getAttributeText(new javax.xml.namespace.QName("type")) != null) {
                    // Feld (Foliennummer, Datum), das POI zu einem Textlauf gemacht hat
                    cursor.setName(new javax.xml.namespace.QName(DRAWING_NS, "fld", "a"));
                } else if (run instanceof org.openxmlformats.schemas.drawingml.x2006.main.CTRegularTextRun r
                        && r.getT() == null) {
                    cursor.setName(new javax.xml.namespace.QName(DRAWING_NS, "br", "a"));
                }
            }
        }
    }

    /**
     * Schreibt in Foliennummer-Felder ({@code a:fld type="slidenum"}) die tatsächliche Nummer. PowerPoint rechnet
     * sie beim Öffnen ohnehin neu, LibreOffice und damit der PDF-Export zeigen aber den gespeicherten Text – nach
     * Kopieren, Entfernen oder Verschieben von Folien wäre er falsch.
     */
    public static void refreshSlideNumbers(XMLSlideShow show) {
        var slides = show.getSlides();
        for (int i = 0; i < slides.size(); i++) {
            var fields = slides.get(i).getXmlObject().selectPath("declare namespace a='" + DRAWING_NS + "' .//a:fld");
            for (var field : fields) {
                if (field instanceof org.openxmlformats.schemas.drawingml.x2006.main.CTTextField f
                        && "slidenum".equals(f.getType())) {
                    f.setT(String.valueOf(i + 1));
                }
            }
        }
    }
}
