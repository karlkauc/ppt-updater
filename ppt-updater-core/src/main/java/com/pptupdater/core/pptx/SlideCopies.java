package com.pptupdater.core.pptx;

import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFSlide;
import org.apache.poi.xslf.usermodel.XSLFSlideLayout;
import org.apache.poi.xslf.usermodel.XSLFSlideMaster;
import org.apache.poi.xslf.usermodel.XSLFTextShape;
import org.openxmlformats.schemas.drawingml.x2006.main.CTTextBody;
import org.openxmlformats.schemas.presentationml.x2006.main.CTShape;

/**
 * Copies slides – within a presentation (slide per data row) or from another file (append).
 * Shapes, images, tables and charts (with their own workbook) are taken over through POI's {@code importContent},
 * as are background, hiding and speaker notes.
 */
public final class SlideCopies {

    private SlideCopies() {
    }

    /** Copy of the slide with the same layout, appended at the end (set the position yourself afterwards). */
    public static XSLFSlide copy(XMLSlideShow show, XSLFSlide source) {
        XSLFSlide copy = show.createSlide(source.getSlideLayout());
        fill(show, copy, source);
        return copy;
    }

    /**
     * Appends a slide from another presentation at the end. The layout is looked up by name in the slide master of
     * the target presentation, otherwise the first layout applies.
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

    /** Text placeholder of the speaker notes, otherwise {@code null}. */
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
     * When copying, POI turns line breaks ({@code a:br}) into text runs without text ({@code a:r} without {@code a:t})
     * and fields ({@code a:fld}, e.g. slide number) into text runs with field attributes; PowerPoint reports both as
     * corrupt. Such runs become line breaks or fields again.
     */
    static void restoreLineBreaks(XSLFSlide slide) {
        var runs = slide.getXmlObject().selectPath("declare namespace a='" + DRAWING_NS + "' .//a:r");
        for (var run : runs) {
            try (var cursor = run.newCursor()) {
                if (cursor.getAttributeText(new javax.xml.namespace.QName("type")) != null) {
                    // field (slide number, date) that POI turned into a text run
                    cursor.setName(new javax.xml.namespace.QName(DRAWING_NS, "fld", "a"));
                } else if (run instanceof org.openxmlformats.schemas.drawingml.x2006.main.CTRegularTextRun r
                        && r.getT() == null) {
                    cursor.setName(new javax.xml.namespace.QName(DRAWING_NS, "br", "a"));
                }
            }
        }
    }

    /**
     * Writes the actual number into slide number fields ({@code a:fld type="slidenum"}). PowerPoint recalculates
     * it on opening anyway, but LibreOffice and thus the PDF export show the stored text – after copying,
     * removing or moving slides it would be wrong.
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
