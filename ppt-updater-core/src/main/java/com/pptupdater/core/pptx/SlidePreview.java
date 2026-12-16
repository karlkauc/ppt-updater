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
 * Slide preview (F14): renders slides of the template as images and returns the positions of the named
 * shapes so the user interface can draw them as clickable areas.
 *
 * <p>Rendering uses Apache POI. It is a preview, not an exact PowerPoint rendering; POI does not draw
 * charts, but their area is still returned as a shape.
 */
public final class SlidePreview implements com.pptupdater.core.document.TemplatePreview {

    /**
     * A named shape on a slide; coordinates in points (1/72 inch) on the slide.
     *
     * @param kind kind such as "Text", "Table", "Chart"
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

    /** Slide size in points. */
    public Dimension pageSize() {
        return show.getPageSize();
    }

    /**
     * Renders a slide.
     *
     * @param number slide number from 1
     * @param width  width of the image in pixels; the height follows from the aspect ratio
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
                // the preview is best effort: an incompletely rendered slide instead of failing
            }
        } finally {
            g.dispose();
        }
        return image;
    }

    /** Named shapes of a slide in drawing order, also from groups. */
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

    /** Collects named shapes; groups convert the coordinates of their children into slide coordinates. */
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
