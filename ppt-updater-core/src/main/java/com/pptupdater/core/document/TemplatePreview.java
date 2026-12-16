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
 * Vorschau einer Vorlage als Seitenbilder mit den Positionen ihrer Ziele, damit die Oberfläche sie anklickbar
 * einzeichnen kann. PowerPoint: Folien ({@link SlidePreview}); Excel: ein Blatt je Seite; Word: vereinfacht umbrochene
 * Seiten. Excel und Word sind vereinfachte Darstellungen, keine exakte Office-Ansicht.
 */
public interface TemplatePreview extends Closeable {

    /** Anzahl der Seiten (Folien, Blätter, Seiten). */
    int pageCount();

    /** Größe einer Seite in Punkt (1/72 Zoll). */
    Dimension2D pageSize(int number);

    /**
     * Rendert eine Seite.
     *
     * @param number Seite ab 1
     * @param width  Breite des Bildes in Pixel; die Höhe ergibt sich aus dem Seitenverhältnis
     */
    BufferedImage render(int number, int width);

    /** Benannte Ziele einer Seite in Punkt, in Zeichenreihenfolge. */
    List<SlidePreview.ShapeBox> shapes(int number);

    /** Beschriftung der Seite, z. B. „Folie 2 von 14“ oder „Blatt Bericht (1 von 3)“. */
    String pageLabel(int number);

    /** Ob sich Ziele in der Vorschau umbenennen lassen (nur PowerPoint). */
    default boolean canRename() {
        return false;
    }

    /** Öffnet die Vorschau passend zur Endung der Vorlage. */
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
