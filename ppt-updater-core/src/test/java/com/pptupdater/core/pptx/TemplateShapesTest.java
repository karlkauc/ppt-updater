package com.pptupdater.core.pptx;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pptupdater.core.config.BindingType;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TemplateShapesTest {

    @Test
    void readsShapesOfExampleTemplate() throws Exception {
        var shapes = TemplateShapes.read(Path.of("..", "examples", "Monatsreport_Template.pptx"));

        assertThat(shapes).extracting(TemplateShapes.ShapeInfo::name).contains(
                "txt_fondsname", "tbl_kennzahlen", "chart_performance", "txt_fusszeile");
        var footer = shapes.stream().filter(s -> s.name().equals("txt_fusszeile")).findFirst().orElseThrow();
        assertThat(footer.slides()).containsExactly(2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19);
        assertThat(footer.suggestedType()).isEqualTo(BindingType.TEXT);
        var chart = shapes.stream().filter(s -> s.name().equals("chart_risiko")).findFirst().orElseThrow();
        assertThat(chart.kind()).isEqualTo("Chart");
        assertThat(chart.suggestedType()).isEqualTo(BindingType.CHART);
    }

    @Test
    void reportsUnreadableFile(@TempDir Path dir) throws Exception {
        Path broken = Files.writeString(dir.resolve("kaputt.pptx"), "kein PowerPoint");
        assertThatThrownBy(() -> TemplateShapes.read(broken)).isInstanceOf(IOException.class);
    }
}
