package com.pptupdater.core.binding;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.data.QueryResult;
import com.pptupdater.core.format.ValueFormatter;
import com.pptupdater.core.pptx.NamedShape;
import com.pptupdater.core.pptx.ShapeIndex;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;
import org.apache.poi.sl.usermodel.PictureData.PictureType;
import org.apache.poi.xslf.usermodel.XSLFPictureData;
import org.apache.poi.xslf.usermodel.XSLFPictureShape;
import org.apache.poi.xslf.usermodel.XSLFRelation;
import org.apache.poi.xslf.usermodel.XSLFSheet;
import org.openxmlformats.schemas.drawingml.x2006.main.CTBlip;
import org.openxmlformats.schemas.drawingml.x2006.main.CTBlipFillProperties;
import org.openxmlformats.schemas.presentationml.x2006.main.CTPicture;

/**
 * Bild-Binding: ersetzt ein Bild der Vorlage (z. B. ein Logo oder eine Grafik).
 *
 * <ul>
 *   <li>Der erste Wert der ersten Ergebniszeile ist entweder Binärdaten (BLOB) oder ein Dateipfad
 *       (absolut oder relativ zur Konfiguration).</li>
 *   <li>Formate: PNG, JPEG, GIF, BMP, TIFF, SVG (mit PNG-Vorschau für ältere Programme), EMF, WMF.</li>
 *   <li>Ziel ist ein Bild der Vorlage oder eine Form; eine Form wird mit dem Bild gefüllt.</li>
 *   <li>Das alte Bild wird aus der Datei entfernt, wenn es nirgends mehr verwendet wird.</li>
 *   <li>Das neue Bild wird in den Rahmen der Vorlage eingepasst: Seitenverhältnis bleibt, zentriert,
 *       Zuschnitt der Vorlage entfällt.</li>
 *   <li>Keine Zeile oder ein leerer Wert: Das Bild der Vorlage bleibt (Warnung).</li>
 * </ul>
 */
public final class ImageBinder implements Binder<NamedShape> {

    /** Gelesenes Bild; bei SVG zusätzlich die PNG-Vorschau. */
    public record Image(byte[] bytes, PictureType type, int width, int height, byte[] preview) {
    }

    @Override
    public void apply(List<NamedShape> targets, BindingConfig binding, BindingData data,
                      ValueFormatter formatter, BindingReport report) throws BindingException {
        QueryResult result = data.result();
        if (result == null) {
            throw new BindingException(tr("Bild-Binding braucht eine Abfrage"));
        }
        List<org.apache.poi.xslf.usermodel.XSLFSimpleShape> pictures = new ArrayList<>();
        for (NamedShape target : targets) {
            if (target.shape() instanceof XSLFPictureShape picture) {
                pictures.add(picture);
            } else if (target.shape() instanceof org.apache.poi.xslf.usermodel.XSLFAutoShape form) {
                pictures.add(form);
            } else {
                throw new BindingException(tr("Shape auf Folie %d ist kein Bild und keine Form, sondern %s",
                        target.slideNumber(), ShapeIndex.kindLabel(target.kind())));
            }
        }
        if (result.isEmpty() || result.columns().isEmpty()) {
            report.warn(tr("Abfrage lieferte keine Zeilen; Bild bleibt wie in der Vorlage"));
            return;
        }
        if (result.rowCount() > 1) {
            report.warn(tr("Abfrage lieferte %d Zeilen; nur die erste wird verwendet", result.rowCount()));
        }
        Object value = result.rows().getFirst().getFirst();
        if (value == null || value instanceof String s && s.isBlank()) {
            report.warn(tr("Wert ist leer; Bild bleibt wie in der Vorlage"));
            return;
        }
        Image image = read(value, data.baseDir());
        for (var shape : pictures) {
            if (shape instanceof XSLFPictureShape picture) {
                replace(picture, image);
            } else {
                fillShape(shape, image);
            }
        }
        report.info(pictures.size() > 1
                ? tr("Bild ersetzt (%s, %d×%d Pixel) in %d Shapes", image.type().name(), image.width(),
                        image.height(), pictures.size())
                : tr("Bild ersetzt (%s, %d×%d Pixel)", image.type().name(), image.width(), image.height()));
    }

    /** Liest und prüft das Bild, bevor etwas verändert wird. */
    public static Image read(Object value, Path baseDir) throws BindingException {
        byte[] bytes;
        String source;
        if (value instanceof byte[] b) {
            bytes = b;
            source = tr("Binärdaten");
        } else if (value instanceof String text) {
            Path file;
            try {
                file = Path.of(text.strip());
            } catch (InvalidPathException e) {
                throw new BindingException(tr("'%s' ist kein gültiger Dateipfad", text), e);
            }
            if (!file.isAbsolute() && baseDir != null) {
                file = baseDir.resolve(file);
            }
            try {
                bytes = Files.readAllBytes(file);
            } catch (IOException e) {
                throw new BindingException(tr("Bilddatei nicht lesbar: %s", file), e);
            }
            source = file.toString();
        } else {
            throw new BindingException(tr("Erwartet Binärdaten oder einen Dateipfad, nicht %s",
                    value.getClass().getSimpleName()));
        }
        PictureType type = detect(bytes);
        if (type == null) {
            throw new BindingException(tr("Unbekanntes Bildformat in %s (erwartet PNG, JPEG, GIF, BMP, TIFF, SVG, EMF"
                    + " oder WMF)", source));
        }
        if (type == PictureType.SVG) {
            return svg(bytes, source);
        }
        if (type == PictureType.EMF || type == PictureType.WMF) {
            java.awt.Dimension size;
            try {
                size = type == PictureType.EMF ? new org.apache.poi.sl.image.ImageHeaderEMF(bytes, 0).getSize()
                        : new org.apache.poi.sl.image.ImageHeaderWMF(bytes, 0).getSize();
            } catch (RuntimeException e) {
                throw new BindingException(tr("Bild in %s nicht lesbar", source), e);
            }
            return new Image(bytes, type, Math.max(1, size.width), Math.max(1, size.height), null);
        }
        BufferedImage decoded;
        try {
            decoded = ImageIO.read(new ByteArrayInputStream(bytes));
        } catch (IOException e) {
            decoded = null;
        }
        if (decoded == null) {
            throw new BindingException(tr("Bild in %s nicht lesbar", source));
        }
        return new Image(bytes, type, decoded.getWidth(), decoded.getHeight(), null);
    }

    /** SVG mit PNG-Vorschau (PowerPoint zeigt das SVG, ältere Programme die Vorschau). */
    private static Image svg(byte[] bytes, String source) throws BindingException {
        try {
            var renderer = new org.apache.poi.xslf.draw.SVGImageRenderer();
            renderer.loadImage(bytes, PictureType.SVG.contentType);
            java.awt.geom.Dimension2D size = renderer.getDimension();
            int width = (int) Math.max(1, Math.round(size.getWidth()));
            int height = (int) Math.max(1, Math.round(size.getHeight()));
            // Vorschau mit doppelter Auflösung, damit sie auch vergrößert noch scharf ist
            BufferedImage image = renderer.getImage(new java.awt.Dimension(width * 2, height * 2));
            var png = new java.io.ByteArrayOutputStream();
            ImageIO.write(image, "png", png);
            return new Image(bytes, PictureType.SVG, width, height, png.toByteArray());
        } catch (IOException | RuntimeException e) {
            throw new BindingException(tr("SVG-Bild in %s nicht lesbar: %s", source, e.getMessage()), e);
        }
    }

    static PictureType detect(byte[] b) {
        if (startsWith(b, 0x89, 'P', 'N', 'G')) {
            return PictureType.PNG;
        }
        if (startsWith(b, 0xFF, 0xD8, 0xFF)) {
            return PictureType.JPEG;
        }
        if (startsWith(b, 'G', 'I', 'F', '8')) {
            return PictureType.GIF;
        }
        if (startsWith(b, 'B', 'M')) {
            return PictureType.BMP;
        }
        if (startsWith(b, 'I', 'I', '*', 0) || startsWith(b, 'M', 'M', 0, '*')) {
            return PictureType.TIFF;
        }
        if (b.length > 44 && b[40] == ' ' && b[41] == 'E' && b[42] == 'M' && b[43] == 'F') {
            return PictureType.EMF;
        }
        if (startsWith(b, 0xD7, 0xCD, 0xC6, 0x9A) || startsWith(b, 0x01, 0x00, 0x09, 0x00)
                || startsWith(b, 0x02, 0x00, 0x09, 0x00)) {
            return PictureType.WMF;
        }
        String head = new String(b, 0, Math.min(b.length, 1024), java.nio.charset.StandardCharsets.UTF_8).strip();
        if ((head.startsWith("<?xml") || head.startsWith("<svg") || head.startsWith("\uFEFF")) && head.contains("<svg")) {
            return PictureType.SVG;
        }
        return null;
    }

    private static boolean startsWith(byte[] bytes, int... prefix) {
        if (bytes.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if ((bytes[i] & 0xFF) != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    /** Bilddaten an das Blatt hängen; liefert die Beziehungs-ID (bei SVG die der PNG-Vorschau). */
    private static String attach(XSLFSheet sheet, Image image) {
        boolean svg = image.type() == PictureType.SVG;
        XSLFPictureData data = sheet.getSlideShow().addPicture(svg ? image.preview() : image.bytes(),
                svg ? PictureType.PNG : image.type());
        return sheet.addRelation(null, XSLFRelation.IMAGES, data).getRelationship().getId();
    }

    /** Füllt eine Form mit dem Bild (gestreckt auf die Form). */
    private static void fillShape(org.apache.poi.xslf.usermodel.XSLFSimpleShape shape, Image image) {
        var spPr = (org.openxmlformats.schemas.drawingml.x2006.main.CTShapeProperties) shape.getXmlObject()
                .selectPath("declare namespace p='http://schemas.openxmlformats.org/presentationml/2006/main' ./p:spPr")[0];
        String old = spPr.isSetBlipFill() && spPr.getBlipFill().isSetBlip() ? spPr.getBlipFill().getBlip().getEmbed()
                : null;
        for (Runnable unset : List.<Runnable>of(() -> { if (spPr.isSetNoFill()) spPr.unsetNoFill(); },
                () -> { if (spPr.isSetSolidFill()) spPr.unsetSolidFill(); },
                () -> { if (spPr.isSetGradFill()) spPr.unsetGradFill(); },
                () -> { if (spPr.isSetPattFill()) spPr.unsetPattFill(); },
                () -> { if (spPr.isSetGrpFill()) spPr.unsetGrpFill(); },
                () -> { if (spPr.isSetBlipFill()) spPr.unsetBlipFill(); })) {
            unset.run();
        }
        var blipFill = spPr.addNewBlipFill();
        blipFill.addNewBlip().setEmbed(attach(shape.getSheet(), image));
        blipFill.addNewStretch().addNewFillRect();
        dropUnused(shape.getSheet(), old);
    }

    /**
     * Entfernt ein Bild, das auf dem Blatt nicht mehr verwendet wird (Beziehung und – wenn nichts anderes darauf
     * verweist – den Teil), damit die Datei nicht mit alten Bildern wächst.
     */
    private static void dropUnused(XSLFSheet sheet, String id) {
        if (id == null || sheet.getXmlObject().xmlText().contains("\"" + id + "\"")) {
            return;
        }
        try {
            var picture = sheet.getRelationById(id);
            if (picture == null) {
                return;
            }
            // POI entfernt Beziehung und – wenn unbenutzt – den Bildteil nur über diese geschützte Methode
            var remove = org.apache.poi.ooxml.POIXMLDocumentPart.class.getDeclaredMethod("removeRelation",
                    org.apache.poi.ooxml.POIXMLDocumentPart.class, boolean.class);
            remove.setAccessible(true);
            remove.invoke(sheet, picture, true);
        } catch (ReflectiveOperationException | RuntimeException e) {
            // Aufräumen ist nur eine Optimierung; das Bild bleibt dann ungenutzt in der Datei
        }
    }

    /** Hängt das Bild an die Folie, verweist das Shape darauf und passt es in den Rahmen ein. */
    private static void replace(XSLFPictureShape picture, Image image) {
        XSLFSheet sheet = picture.getSheet();
        String id = attach(sheet, image);

        CTBlipFillProperties fill = ((CTPicture) picture.getXmlObject()).getBlipFill();
        CTBlip blip = fill.isSetBlip() ? fill.getBlip() : fill.addNewBlip();
        String old = blip.isSetEmbed() ? blip.getEmbed() : null;
        blip.setEmbed(id);
        if (blip.isSetLink()) {
            blip.unsetLink();
        }
        // Erweiterungen wie eine SVG-Fassung des alten Bildes würden das neue überdecken
        if (blip.isSetExtLst()) {
            blip.unsetExtLst();
        }
        if (fill.isSetSrcRect()) {
            fill.unsetSrcRect();
        }
        if (image.type() == PictureType.SVG) {
            picture.setSvgImage(sheet.getSlideShow().addPicture(image.bytes(), PictureType.SVG));
        }
        dropUnused(sheet, old);

        Rectangle2D frame = picture.getAnchor();
        double imageRatio = (double) image.width() / image.height();
        double frameRatio = frame.getWidth() / frame.getHeight();
        double width = imageRatio > frameRatio ? frame.getWidth() : frame.getHeight() * imageRatio;
        double height = imageRatio > frameRatio ? frame.getWidth() / imageRatio : frame.getHeight();
        picture.setAnchor(new Rectangle2D.Double(frame.getX() + (frame.getWidth() - width) / 2,
                frame.getY() + (frame.getHeight() - height) / 2, width, height));
    }

}
