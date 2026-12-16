package com.pptupdater.core.document;

import static org.assertj.core.api.Assertions.assertThat;

import com.pptupdater.core.pptx.SlidePreview;
import com.pptupdater.core.pptx.SlidePreview.ShapeBox;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Vorschau der Beispielvorlagen aller drei Formate: Seiten, Beschriftung, Zielkästen, gerendertes Bild. */
class TemplatePreviewTest {

    private static final Path EXAMPLES = Path.of("..", "examples");

    private static List<String> names(List<ShapeBox> boxes) {
        return boxes.stream().map(ShapeBox::name).toList();
    }

    /** Anteil nicht weißer Pixel – ein leeres Bild wäre ein Fehler beim Zeichnen. */
    private static double ink(BufferedImage image) {
        int dark = 0;
        for (int y = 0; y < image.getHeight(); y += 2) {
            for (int x = 0; x < image.getWidth(); x += 2) {
                if ((image.getRGB(x, y) & 0xFFFFFF) != 0xFFFFFF) {
                    dark++;
                }
            }
        }
        return dark / (image.getWidth() * image.getHeight() / 4.0);
    }

    @Test
    void excelShowsOneSheetPerPageWithTargets() throws Exception {
        try (TemplatePreview p = TemplatePreview.open(EXAMPLES.resolve("RiskReport_Template.xlsx"))) {
            assertThat(p.pageCount()).isEqualTo(3);
            assertThat(p.pageLabel(1)).isEqualTo("Blatt Report (1 von 3)");
            assertThat(p.canRename()).isFalse();
            assertThat(names(p.shapes(1))).contains("tbl_key_figures", "kf_volatility", "chart_performance",
                    "chart_risk", "img_logo");
            assertThat(names(p.shapes(2))).containsExactly("positions");
            // Bereiche zuerst (größte Fläche), damit kleinere Ziele darüber anklickbar bleiben
            List<ShapeBox> boxes = p.shapes(1);
            assertThat(boxes.getFirst().width() * boxes.getFirst().height())
                    .isGreaterThanOrEqualTo(boxes.getLast().width() * boxes.getLast().height());
            ShapeBox kz = boxes.stream().filter(b -> b.name().equals("kf_volatility")).findFirst().orElseThrow();
            assertThat(kz.kind()).isEqualTo("Bereich");
            assertThat(kz.x()).isGreaterThan(28);
            BufferedImage image = p.render(1, 600);
            assertThat(image.getWidth()).isEqualTo(600);
            assertThat(ink(image)).isGreaterThan(0.05);
        }
    }

    @Test
    void wordPaginatesAndMarksControlsBookmarksTablesAndDrawings() throws Exception {
        try (TemplatePreview p = TemplatePreview.open(EXAMPLES.resolve("Factsheet_Template.docx"))) {
            assertThat(p.pageCount()).isEqualTo(2);
            assertThat(p.pageLabel(2)).isEqualTo("Seite 2 von 2");
            assertThat(p.pageSize(1).getWidth()).isBetween(590.0, 600.0);
            List<ShapeBox> first = p.shapes(1);
            assertThat(names(first)).contains("ctl_comment", "bm_currency", "tbl_key_figures", "chart_performance",
                    "img_logo").doesNotContain("document", "Kommentar");
            assertThat(names(p.shapes(2))).contains("chart_risk", "tbl_positions");
            ShapeBox bookmark = first.stream().filter(b -> b.name().equals("bm_currency")).findFirst().orElseThrow();
            assertThat(bookmark.kind()).isEqualTo("Textmarke");
            assertThat(bookmark.width()).isLessThan(100);
            ShapeBox table = first.stream().filter(b -> b.name().equals("tbl_key_figures")).findFirst().orElseThrow();
            assertThat(table.y()).isGreaterThan(bookmark.y());
            assertThat(ink(p.render(1, 600))).isGreaterThan(0.02);
        }
    }

    @Test
    void powerPointKeepsSlidePreview() throws Exception {
        try (TemplatePreview p = TemplatePreview.open(EXAMPLES.resolve("MonthlyReport_Template.pptx"))) {
            assertThat(p).isInstanceOf(SlidePreview.class);
            assertThat(p.canRename()).isTrue();
            assertThat(p.pageLabel(1)).isEqualTo("Folie 1 von " + p.pageCount());
        }
    }
}
