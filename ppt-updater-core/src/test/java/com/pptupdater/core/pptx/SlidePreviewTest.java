package com.pptupdater.core.pptx;

import static com.pptupdater.core.testsupport.TestDecks.name;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.pptupdater.core.testsupport.TestDecks;
import java.awt.Rectangle;
import java.nio.file.Files;
import java.nio.file.Path;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SlidePreviewTest {

    @Test
    void rendersExampleTemplateAndListsShapes() throws Exception {
        try (var preview = SlidePreview.open(Path.of("..", "examples", "Monatsreport_Template.pptx"))) {
            assertThat(preview.slideCount()).isEqualTo(19);
            var image = preview.render(1, 960);
            assertThat(image.getWidth()).isEqualTo(960);
            assertThat(image.getHeight()).isEqualTo(540);
            // Titelfolie hat einen dunkelblauen Hintergrund
            assertThat(image.getRGB(10, 10) & 0xFFFFFF).isEqualTo(0x1F3A5F);

            var slide2 = preview.shapes(2);
            assertThat(slide2).extracting(SlidePreview.ShapeBox::name)
                    .containsExactly("titel", "tbl_kennzahlen", "txt_kommentar", "txt_fusszeile");
            var table = slide2.get(1);
            assertThat(table.kind()).isEqualTo("Tabelle");
            assertThat(table.x()).isCloseTo(60, within(0.5));
            assertThat(table.y()).isCloseTo(100, within(0.5));
            assertThat(table.width()).isCloseTo(840, within(0.5));
            assertThat(preview.shapes(3)).extracting(SlidePreview.ShapeBox::kind).contains("Chart");
            assertThatThrownBy(() -> preview.shapes(20)).hasMessageContaining("1 bis 19");
        }
    }

    @Test
    void mapsGroupChildrenToSlideCoordinates(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("gruppe.pptx");
        try (var show = new XMLSlideShow()) {
            var group = name(show.createSlide().createGroup(), "grp");
            group.setAnchor(new Rectangle(100, 100, 200, 100));
            group.setInteriorAnchor(new Rectangle(0, 0, 400, 200));
            var child = name(group.createTextBox(), "txt_in_gruppe");
            child.setAnchor(new Rectangle(200, 100, 100, 50));
            Files.write(file, TestDecks.bytes(show));
        }
        try (var preview = SlidePreview.open(file)) {
            var box = preview.shapes(1).stream().filter(b -> b.name().equals("txt_in_gruppe")).findFirst()
                    .orElseThrow();
            // halber Maßstab, verschoben um den Gruppenursprung
            assertThat(box.x()).isCloseTo(200, within(0.5));
            assertThat(box.y()).isCloseTo(150, within(0.5));
            assertThat(box.width()).isCloseTo(50, within(0.5));
            assertThat(box.height()).isCloseTo(25, within(0.5));
        }
    }
}
