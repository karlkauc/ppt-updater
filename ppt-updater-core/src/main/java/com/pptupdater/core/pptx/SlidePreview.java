package com.pptupdater.core.pptx;

import static com.pptupdater.core.i18n.I18n.tr;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFGroupShape;
import org.apache.poi.xslf.usermodel.XSLFShape;
import org.apache.poi.xslf.usermodel.XSLFSlide;

/**
 * Folienvorschau (F14): rendert Folien der Vorlage als Bild und liefert die Positionen der benannten
 * Shapes, damit die Oberfläche sie anklickbar einzeichnen kann.
 *
 * <p>Gerendert wird mit Apache POI. Das ist eine Vorschau, keine exakte PowerPoint-Darstellung; Charts
 * zeichnet POI nicht, ihre Fläche wird trotzdem als Shape geliefert.
 */
public final class SlidePreview implements com.pptupdater.core.document.TemplatePreview {

    /**
     * Ein benanntes Shape auf einer Folie; Koordinaten in Punkt (1/72 Zoll) auf der Folie.
     *
     * @param kind Art wie „Text“, „Tabelle“, „Chart“
     */
    public record ShapeBox(String name, String kind, double x, double y, double width, double height) {
    }

    private final XMLSlideShow show;

    private SlidePreview(XMLSlideShow show) {
        this.show = show;
    }

    public static SlidePreview open(Path template) throws IOException {
        try (InputStream in = Files.newInputStream(template)) {
            return new SlidePreview(new XMLSlideShow(in));
        } catch (RuntimeException e) {
            throw new IOException(tr("Vorlage nicht lesbar: %s", e.getMessage()), e);
        }
    }

    public int slideCount() {
        return show.getSlides().size();
    }

    @Override
    public int pageCount() {
        return slideCount();
    }

    @Override
    public java.awt.geom.Dimension2D pageSize(int number) {
        return pageSize();
    }

    @Override
    public String pageLabel(int number) {
        return tr("Folie %d von %d", number, slideCount());
    }

    @Override
    public boolean canRename() {
        return true;
    }

    /** Foliengröße in Punkt. */
    public Dimension pageSize() {
        return show.getPageSize();
    }

    /**
     * Rendert eine Folie.
     *
     * @param number Foliennummer ab 1
     * @param width  Breite des Bildes in Pixel; die Höhe ergibt sich aus dem Seitenverhältnis
     */
    @Override
    public BufferedImage render(int number, int width) {
        Dimension page = pageSize();
        double scale = (double) width / page.width;
        int height = (int) Math.round(page.height * scale);
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            g.setPaint(Color.WHITE);
            g.fillRect(0, 0, width, height);
            g.scale(scale, scale);
            try {
                slide(number).draw(g);
            } catch (RuntimeException e) {
                // Vorschau ist best effort: unvollständig gerenderte Folie statt Abbruch
            }
        } finally {
            g.dispose();
        }
        return image;
    }

    /** Benannte Shapes einer Folie in Zeichenreihenfolge, auch aus Gruppen. */
    @Override
    public List<ShapeBox> shapes(int number) {
        List<ShapeBox> boxes = new ArrayList<>();
        collect(slide(number).getShapes(), new AffineTransform(), boxes);
        return boxes;
    }

    private XSLFSlide slide(int number) {
        if (number < 1 || number > slideCount()) {
            throw new IllegalArgumentException(tr("Folie %d gibt es nicht (1 bis %d)", number, slideCount()));
        }
        return show.getSlides().get(number - 1);
    }

    /** Sammelt benannte Shapes; Gruppen rechnen ihre Kind-Koordinaten in Folienkoordinaten um. */
    private static void collect(List<XSLFShape> shapes, AffineTransform toSlide, List<ShapeBox> boxes) {
        for (XSLFShape shape : shapes) {
            Rectangle2D anchor = shape.getAnchor();
            String name = shape.getShapeName();
            if (name != null && !name.isBlank() && anchor != null) {
                Point2D a = toSlide.transform(new Point2D.Double(anchor.getX(), anchor.getY()), null);
                Point2D b = toSlide.transform(new Point2D.Double(anchor.getMaxX(), anchor.getMaxY()), null);
                boxes.add(new ShapeBox(name, ShapeIndex.kindOf(shape), Math.min(a.getX(), b.getX()),
                        Math.min(a.getY(), b.getY()), Math.abs(b.getX() - a.getX()), Math.abs(b.getY() - a.getY())));
            }
            if (shape instanceof XSLFGroupShape group) {
                Rectangle2D outer = group.getAnchor();
                Rectangle2D inner = group.getInteriorAnchor();
                AffineTransform child = new AffineTransform(toSlide);
                if (outer != null && inner != null && inner.getWidth() > 0 && inner.getHeight() > 0) {
                    child.translate(outer.getX(), outer.getY());
                    child.scale(outer.getWidth() / inner.getWidth(), outer.getHeight() / inner.getHeight());
                    child.translate(-inner.getX(), -inner.getY());
                }
                collect(group.getShapes(), child, boxes);
            }
        }
    }

    @Override
    public void close() throws IOException {
        show.close();
    }
}
