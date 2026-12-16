package com.pptupdater.core.binding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.config.BindingType;
import com.pptupdater.core.data.QueryResult;
import com.pptupdater.core.format.ValueFormatter;
import com.pptupdater.core.pptx.ShapeIndex;
import com.pptupdater.core.testsupport.TestDecks;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import org.apache.poi.sl.usermodel.PictureData.PictureType;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFPictureShape;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ImageBinderTest {

    private static final BindingConfig BINDING =
            new BindingConfig("img_logo", BindingType.IMAGE, "db", "SELECT ...", null, null, null, false);

    @TempDir
    Path dir;

    private XMLSlideShow show = new XMLSlideShow();
    private final BindingReport report = new BindingReport();

    @BeforeEach
    void template() throws Exception {
        var picture = show.createSlide().createPicture(show.addPicture(png(10, 10), PictureType.PNG));
        TestDecks.name(picture, "img_logo");
        picture.setAnchor(new Rectangle(100, 100, 200, 100));
    }

    @AfterEach
    void close() throws Exception {
        show.close();
    }

    private static byte[] png(int width, int height) throws Exception {
        var out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", out);
        return out.toByteArray();
    }

    private void apply(Object value) throws Exception {
        XMLSlideShow loaded = TestDecks.roundTrip(show);
        show.close();
        show = loaded;
        var result = new QueryResult(List.of("LOGO"), List.of(Arrays.asList(value)));
        new ImageBinder().apply(ShapeIndex.of(show).find("img_logo"), BINDING,
                new BindingData(Map.of(), result, dir), new ValueFormatter(), report);
    }

    private XSLFPictureShape reread() throws Exception {
        XMLSlideShow reread = TestDecks.roundTrip(show);
        show.close();
        show = reread;
        return (XSLFPictureShape) ShapeIndex.of(show).find("img_logo").getFirst().shape();
    }

    @Test
    void replacesImageFromBlobAndKeepsAspectRatioCentered() throws Exception {
        byte[] wide = png(40, 10);
        apply(wide);

        XSLFPictureShape picture = reread();
        assertThat(picture.getPictureData().getData()).isEqualTo(wide);
        // frame 200×100, image 4:1 → 200×50, vertically centered
        var anchor = picture.getAnchor();
        assertThat(anchor.getWidth()).isEqualTo(200.0);
        assertThat(anchor.getHeight()).isEqualTo(50.0);
        assertThat(anchor.getY()).isEqualTo(125.0);
        assertThat(report.infos()).containsExactly("Bild ersetzt (PNG, 40×10 Pixel)");
    }

    @Test
    void readsImageFileRelativeToConfiguration() throws Exception {
        byte[] tall = png(10, 20);
        Files.createDirectories(dir.resolve("logos"));
        Files.write(dir.resolve("logos/F001.png"), tall);

        apply("logos/F001.png");

        XSLFPictureShape picture = reread();
        assertThat(picture.getPictureData().getData()).isEqualTo(tall);
        assertThat(picture.getAnchor().getWidth()).isEqualTo(50.0);
        assertThat(picture.getAnchor().getX()).isEqualTo(175.0);
    }

    @Test
    void emptyValueKeepsTemplateImage() throws Exception {
        apply(null);
        assertThat(report.warnings()).containsExactly("Wert ist leer; Bild bleibt wie in der Vorlage");
        assertThat(reread().getAnchor().getWidth()).isEqualTo(200.0);
    }

    @Test
    void rejectsUnknownFormatAndMissingFile() {
        assertThatThrownBy(() -> apply("kein Bild".getBytes()))
                .isInstanceOf(BindingException.class)
                .hasMessage("Unbekanntes Bildformat in Binärdaten (erwartet PNG, JPEG, GIF, BMP, TIFF, SVG, EMF oder WMF)");
        assertThatThrownBy(() -> apply("fehlt.png"))
                .isInstanceOf(BindingException.class)
                .hasMessageStartingWith("Bilddatei nicht lesbar: ");
    }
}
