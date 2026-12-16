package com.pptupdater.core.pptx;

import static com.pptupdater.core.testsupport.TestDecks.name;
import static com.pptupdater.core.testsupport.TestDecks.textBox;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ShapeRenamerTest {

    @TempDir
    Path dir;

    /** Folie 1: Fußzeile, Titel 1, Gruppe mit Fußzeile; Folie 2: Fußzeile, Titel 1. */
    private Path deck(String fileName) throws IOException {
        Path file = dir.resolve(fileName);
        try (XMLSlideShow show = new XMLSlideShow(); OutputStream out = Files.newOutputStream(file)) {
            var slide1 = show.createSlide();
            textBox(slide1, "txt_fuss", "{stichtag}");
            textBox(slide1, "Titel 1", "Eins");
            var group = slide1.createGroup();
            name(group, "grp_box");
            name(group.createTextBox(), "txt_in_gruppe");
            var slide2 = show.createSlide();
            textBox(slide2, "txt_fuss", "{stichtag}");
            textBox(slide2, "Titel 1", "Zwei");
            show.write(out);
        }
        return file;
    }

    private static List<String> names(Path file, int slide) throws IOException {
        try (InputStream in = Files.newInputStream(file); XMLSlideShow show = new XMLSlideShow(in)) {
            return ShapeIndex.of(show).all().entrySet().stream()
                    .filter(e -> e.getValue().stream().anyMatch(s -> s.slideNumber() == slide))
                    .map(java.util.Map.Entry::getKey).toList();
        }
    }

    @Test
    void renamesOnlyOnSelectedSlide() throws Exception {
        Path file = deck("vorlage.pptx");

        var result = ShapeRenamer.rename(file, 2, "Titel 1", "  txt_titel ", false);

        assertThat(result.newName()).isEqualTo("txt_titel");
        assertThat(result.slides()).containsExactly(2);
        assertThat(names(file, 1)).contains("Titel 1").doesNotContain("txt_titel");
        assertThat(names(file, 2)).contains("txt_titel").doesNotContain("Titel 1");
    }

    @Test
    void renamesAllOccurrencesAndShapesInGroups() throws Exception {
        Path file = deck("vorlage.pptx");

        assertThat(ShapeRenamer.rename(file, 1, "txt_fuss", "txt_fusszeile", true).slides()).containsExactly(1, 2);
        ShapeRenamer.rename(file, 1, "txt_in_gruppe", "txt_gruppe", false);
        ShapeRenamer.rename(file, 1, "grp_box", "grp_kasten", false);

        assertThat(names(file, 1)).contains("txt_fusszeile", "txt_gruppe", "grp_kasten")
                .doesNotContain("txt_fuss", "txt_in_gruppe", "grp_box");
        assertThat(names(file, 2)).contains("txt_fusszeile");
    }

    @Test
    void allowsNameOfShapeOnOtherSlideButNotOnSameSlide() throws Exception {
        Path file = deck("vorlage.pptx");

        assertThatThrownBy(() -> ShapeRenamer.rename(file, 1, "Titel 1", "txt_fuss", false))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Folie 1");
        ShapeRenamer.rename(file, 2, "Titel 1", "txt_titel", false);
        // auf Folie 1 gibt es txt_titel noch nicht: gleicher Name auf mehreren Folien ist erlaubt
        ShapeRenamer.rename(file, 1, "Titel 1", "txt_titel", false);

        assertThat(names(file, 1)).contains("txt_titel");
    }

    @Test
    void rejectsInvalidNamesAndUnknownShapes() throws Exception {
        Path file = deck("vorlage.pptx");
        byte[] before = Files.readAllBytes(file);

        assertThatThrownBy(() -> ShapeRenamer.rename(file, 1, "Titel 1", "  ", false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ShapeRenamer.rename(file, 1, "Titel 1", "a\tb", false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ShapeRenamer.rename(file, 1, "gibt_es_nicht", "x", false))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("gibt_es_nicht");
        assertThat(ShapeRenamer.rename(file, 1, "Titel 1", "Titel 1", false).slides()).isEmpty();
        assertThat(Files.readAllBytes(file)).isEqualTo(before);
    }

    @Test
    void refusesTemplateOpenInPowerPoint() throws Exception {
        Path file = deck("vorlage.pptx");
        Files.writeString(dir.resolve("~$vorlage.pptx"), "Sperrdatei");

        assertThatThrownBy(() -> ShapeRenamer.rename(file, 1, "Titel 1", "txt_titel", false))
                .isInstanceOf(IOException.class).hasMessageContaining("PowerPoint");
        assertThat(names(file, 1)).contains("Titel 1");
    }

    @Test
    void keepsPotxATemplate() throws Exception {
        Path pptx = deck("vorlage.pptx");
        Path potx = dir.resolve("vorlage.potx");
        // Inhaltstyp einer Vorlage setzen, wie PowerPoint ihn für .potx schreibt
        try (InputStream in = Files.newInputStream(pptx); XMLSlideShow show = new XMLSlideShow(in);
             OutputStream out = Files.newOutputStream(potx)) {
            show.getPackagePart().setContentType(
                    "application/vnd.openxmlformats-officedocument.presentationml.template.main+xml");
            show.write(out);
        }

        ShapeRenamer.rename(potx, 1, "Titel 1", "txt_titel", false);

        try (InputStream in = Files.newInputStream(potx); XMLSlideShow show = new XMLSlideShow(in)) {
            assertThat(show.getPackagePart().getContentType()).contains("template.main");
        }
        assertThat(names(potx, 1)).contains("txt_titel");
    }
}
