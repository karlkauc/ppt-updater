package com.pptupdater.core.docx;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.binding.Binder;
import com.pptupdater.core.binding.BindingData;
import com.pptupdater.core.binding.BindingException;
import com.pptupdater.core.binding.BindingReport;
import com.pptupdater.core.binding.ImageBinder;
import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.data.QueryResult;
import com.pptupdater.core.format.ValueFormatter;
import com.pptupdater.core.pptx.ShapeIndex;
import java.util.ArrayList;
import java.util.List;
import org.apache.poi.openxml4j.exceptions.InvalidFormatException;
import org.apache.poi.sl.usermodel.PictureData.PictureType;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFHeaderFooter;
import org.apache.xmlbeans.XmlObject;
import org.openxmlformats.schemas.drawingml.x2006.main.CTPositiveSize2D;
import org.openxmlformats.schemas.drawingml.x2006.wordprocessingDrawing.CTAnchor;
import org.openxmlformats.schemas.drawingml.x2006.wordprocessingDrawing.CTInline;

/**
 * Bild-Binding für Word: ersetzt ein Bild (Name oder Titel im Alternativtext, oder Bild-Inhaltssteuerelement). Das
 * neue Bild behält sein Seitenverhältnis und wird in den Rahmen der Vorlage eingepasst (linke obere Ecke bleibt).
 * SVG-Bilder werden als PNG-Vorschau eingesetzt.
 */
final class DocxImageBinder implements Binder<DocxTarget> {

    @Override
    public void apply(List<DocxTarget> targets, BindingConfig binding, BindingData data, ValueFormatter formatter,
                      BindingReport report) throws BindingException {
        QueryResult result = data.result();
        if (result == null) {
            throw new BindingException(tr("Bild-Binding braucht eine Abfrage"));
        }
        List<DocxTarget.Drawn> pictures = new ArrayList<>();
        for (DocxTarget target : targets) {
            if (!(target instanceof DocxTarget.Drawn d) || d.blip() == null) {
                throw new BindingException(tr("Ziel %s ist kein Bild, sondern %s", target.location(),
                        ShapeIndex.kindLabel(target.kind())));
            }
            pictures.add(d);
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
        ImageBinder.Image image = ImageBinder.read(value, data.baseDir());
        boolean svg = image.type() == PictureType.SVG;
        byte[] bytes = svg ? image.preview() : image.bytes();
        org.apache.poi.common.usermodel.PictureType format = format(svg ? PictureType.PNG : image.type());
        for (DocxTarget.Drawn picture : pictures) {
            String id;
            try {
                id = switch (picture.part().part()) {
                    case XWPFDocument document -> document.addPictureData(bytes, format);
                    case XWPFHeaderFooter hf -> hf.addPictureData(bytes, format);
                    default -> throw new BindingException(tr("Bild in %s kann nicht ersetzt werden",
                            picture.location()));
                };
            } catch (InvalidFormatException e) {
                throw new BindingException(e.getMessage(), e);
            }
            var blip = picture.blip();
            blip.setEmbed(id);
            if (blip.isSetLink()) {
                blip.unsetLink();
            }
            if (blip.isSetExtLst()) {
                blip.unsetExtLst();
            }
            for (XmlObject fill : picture.drawing().selectPath(
                    "declare namespace pic='http://schemas.openxmlformats.org/drawingml/2006/picture' "
                            + ".//pic:blipFill")) {
                var blipFill = (org.openxmlformats.schemas.drawingml.x2006.main.CTBlipFillProperties) fill;
                if (blipFill.isSetSrcRect()) {
                    blipFill.unsetSrcRect();
                }
            }
            fit(picture, image.width(), image.height());
        }
        report.info(pictures.size() > 1
                ? tr("Bild ersetzt (%s, %d×%d Pixel) in %d Shapes", image.type().name(), image.width(),
                        image.height(), pictures.size())
                : tr("Bild ersetzt (%s, %d×%d Pixel)", image.type().name(), image.width(), image.height()));
    }

    /** Passt die Größe an das Seitenverhältnis des Bilds an, innerhalb des bisherigen Rahmens. */
    private static void fit(DocxTarget.Drawn picture, int width, int height) {
        CTPositiveSize2D extent = switch (picture.drawing()) {
            case CTInline inline -> inline.getExtent();
            case CTAnchor anchor -> anchor.getExtent();
            default -> null;
        };
        if (extent == null || width <= 0 || height <= 0) {
            return;
        }
        long cx = extent.getCx();
        long cy = extent.getCy();
        double imageRatio = (double) width / height;
        if ((double) cx / cy > imageRatio) {
            cx = Math.round(cy * imageRatio);
        } else {
            cy = Math.round(cx / imageRatio);
        }
        extent.setCx(cx);
        extent.setCy(cy);
        for (XmlObject ext : picture.drawing().selectPath(
                "declare namespace a='http://schemas.openxmlformats.org/drawingml/2006/main' .//a:xfrm/a:ext")) {
            var size = (CTPositiveSize2D) ext;
            size.setCx(cx);
            size.setCy(cy);
        }
    }

    private static org.apache.poi.common.usermodel.PictureType format(PictureType type) throws BindingException {
        return switch (type) {
            case PNG -> org.apache.poi.common.usermodel.PictureType.PNG;
            case JPEG -> org.apache.poi.common.usermodel.PictureType.JPEG;
            case GIF -> org.apache.poi.common.usermodel.PictureType.GIF;
            case BMP -> org.apache.poi.common.usermodel.PictureType.BMP;
            case TIFF -> org.apache.poi.common.usermodel.PictureType.TIFF;
            case EMF -> org.apache.poi.common.usermodel.PictureType.EMF;
            case WMF -> org.apache.poi.common.usermodel.PictureType.WMF;
            default -> throw new BindingException(tr("Bildformat %s wird in Word nicht unterstützt", type.name()));
        };
    }
}
