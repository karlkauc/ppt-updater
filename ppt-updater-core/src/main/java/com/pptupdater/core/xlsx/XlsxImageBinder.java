package com.pptupdater.core.xlsx;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.binding.Binder;
import com.pptupdater.core.binding.BindingData;
import com.pptupdater.core.binding.BindingException;
import com.pptupdater.core.binding.BindingReport;
import com.pptupdater.core.binding.ImageBinder;
import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.data.QueryResult;
import com.pptupdater.core.format.ValueFormatter;
import java.util.ArrayList;
import java.util.List;
import org.apache.poi.sl.usermodel.PictureData.PictureType;
import org.apache.poi.ss.util.ImageUtils;
import org.apache.poi.xssf.usermodel.XSSFPicture;
import org.apache.poi.xssf.usermodel.XSSFPictureData;
import org.apache.poi.xssf.usermodel.XSSFRelation;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.openxmlformats.schemas.drawingml.x2006.main.CTBlip;
import org.openxmlformats.schemas.drawingml.x2006.main.CTBlipFillProperties;

/**
 * Bild-Binding für Excel: ersetzt ein Bild der Zeichnungsebene (Name aus dem Auswahlbereich). Der Rahmen der
 * Vorlage bleibt; das neue Bild wird darin mit seinem Seitenverhältnis mittig eingepasst. SVG-Bilder werden als
 * PNG-Vorschau eingesetzt.
 */
final class XlsxImageBinder implements Binder<XlsxTarget> {

    @Override
    public void apply(List<XlsxTarget> targets, BindingConfig binding, BindingData data, ValueFormatter formatter,
                      BindingReport report) throws BindingException {
        QueryResult result = data.result();
        if (result == null) {
            throw new BindingException(tr("Bild-Binding braucht eine Abfrage"));
        }
        List<XSSFPicture> pictures = new ArrayList<>();
        for (XlsxTarget target : targets) {
            if (!(target instanceof XlsxTarget.Drawn d) || !(d.shape() instanceof XSSFPicture picture)) {
                throw new BindingException(tr("Ziel %s ist kein Bild, sondern %s", target.location(),
                        com.pptupdater.core.pptx.ShapeIndex.kindLabel(target.kind())));
            }
            pictures.add(picture);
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
        int format = format(svg ? PictureType.PNG : image.type());
        XSSFWorkbook workbook = pictures.getFirst().getDrawing().getSheet().getWorkbook();
        int index = workbook.addPicture(bytes, format);
        XSSFPictureData pictureData = workbook.getAllPictures().get(index);
        for (XSSFPicture picture : pictures) {
            var relation = picture.getDrawing().addRelation(null, XSSFRelation.IMAGES, pictureData);
            CTBlipFillProperties fill = picture.getCTPicture().getBlipFill();
            CTBlip blip = fill.isSetBlip() ? fill.getBlip() : fill.addNewBlip();
            blip.setEmbed(relation.getRelationship().getId());
            if (blip.isSetLink()) {
                blip.unsetLink();
            }
            if (blip.isSetExtLst()) {
                blip.unsetExtLst();
            }
            if (fill.isSetSrcRect()) {
                fill.unsetSrcRect();
            }
            fit(picture, fill, image.width(), image.height());
        }
        report.info(pictures.size() > 1
                ? tr("Bild ersetzt (%s, %d×%d Pixel) in %d Shapes", image.type().name(), image.width(),
                        image.height(), pictures.size())
                : tr("Bild ersetzt (%s, %d×%d Pixel)", image.type().name(), image.width(), image.height()));
    }

    /** Passt das Bild mit Seitenverhältnis mittig in den Rahmen ein (Ränder über {@code a:fillRect}). */
    private static void fit(XSSFPicture picture, CTBlipFillProperties fill, int width, int height) {
        java.awt.Dimension frame;
        try {
            frame = ImageUtils.getDimensionFromAnchor(picture);
        } catch (RuntimeException e) {
            return;
        }
        if (frame.width <= 0 || frame.height <= 0) {
            return;
        }
        double imageRatio = (double) width / height;
        double frameRatio = (double) frame.width / frame.height;
        var stretch = fill.isSetStretch() ? fill.getStretch() : fill.addNewStretch();
        var rect = stretch.isSetFillRect() ? stretch.getFillRect() : stretch.addNewFillRect();
        // Ränder in Tausendstel Prozent je Seite
        if (imageRatio > frameRatio) {
            int inset = (int) Math.round((1 - frameRatio / imageRatio) / 2 * 100_000);
            rect.setT(inset);
            rect.setB(inset);
            rect.setL(0);
            rect.setR(0);
        } else {
            int inset = (int) Math.round((1 - imageRatio / frameRatio) / 2 * 100_000);
            rect.setL(inset);
            rect.setR(inset);
            rect.setT(0);
            rect.setB(0);
        }
    }

    private static int format(PictureType type) throws BindingException {
        return switch (type) {
            case PNG -> XSSFWorkbook.PICTURE_TYPE_PNG;
            case JPEG -> XSSFWorkbook.PICTURE_TYPE_JPEG;
            case GIF -> XSSFWorkbook.PICTURE_TYPE_GIF;
            case BMP -> XSSFWorkbook.PICTURE_TYPE_BMP;
            case TIFF -> XSSFWorkbook.PICTURE_TYPE_TIFF;
            case EMF -> XSSFWorkbook.PICTURE_TYPE_EMF;
            case WMF -> XSSFWorkbook.PICTURE_TYPE_WMF;
            default -> throw new BindingException(tr("Bildformat %s wird in Excel nicht unterstützt", type.name()));
        };
    }
}
