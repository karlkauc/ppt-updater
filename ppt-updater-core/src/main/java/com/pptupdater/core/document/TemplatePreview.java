package com.pptupdater.core.document;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.pptx.SlidePreview;
import java.awt.geom.Dimension2D;
import java.awt.image.BufferedImage;
import java.io.Closeable;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * Preview of a template as page images with the positions of its targets, so the user interface can draw them
 * as clickable areas. PowerPoint: slides ({@link SlidePreview}); Excel: one sheet per page; Word: pages with a
 * simplified page break. Excel and Word are simplified renderings, not an exact Office view.
 */
public interface TemplatePreview extends Closeable {

    /** Number of pages (slides, sheets, pages). */
    int pageCount();

    /** Size of a page in points (1/72 inch). */
    Dimension2D pageSize(int number);

    /**
     * Renders a page.
     *
     * @param number page from 1
     * @param width  width of the image in pixels; the height follows from the aspect ratio
     */
    BufferedImage render(int number, int width);

    /** Named targets of a page in points, in drawing order. */
    List<SlidePreview.ShapeBox> shapes(int number);

    /** Label of the page, e.g. "Slide 2 of 14" or "Sheet Report (1 of 3)". */
    String pageLabel(int number);

    /** Whether targets can be renamed in the preview (PowerPoint only). */
    default boolean canRename() {
        return false;
    }

    /** Opens the preview matching the extension of the template. */
    static TemplatePreview open(Path template) throws IOException {
        DocumentFormat format = DocumentFormat.of(template).orElse(DocumentFormat.PPTX);
        try {
            return switch (format) {
                case PPTX -> SlidePreview.open(template);
                case XLSX -> com.pptupdater.core.xlsx.XlsxPreview.open(template);
                case DOCX -> com.pptupdater.core.docx.DocxPreview.open(template);
            };
        } catch (RuntimeException e) {
            throw new IOException(tr("Vorlage nicht lesbar: %s", e.getMessage()), e);
        }
    }
}
