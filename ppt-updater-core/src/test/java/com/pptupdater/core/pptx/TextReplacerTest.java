package com.pptupdater.core.pptx;

import static com.pptupdater.core.testsupport.TestDecks.textBox;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.Optional;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFTextBox;
import org.apache.poi.xslf.usermodel.XSLFTextRun;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class TextReplacerTest {

    private final XMLSlideShow show = new XMLSlideShow();

    @AfterEach
    void close() throws Exception {
        show.close();
    }

    private static Optional<String> values(Placeholder p) {
        return Optional.ofNullable(Map.of("stichtag", "31.10.2026", "fonds", "Global Equity").get(p.name()));
    }

    @Test
    void replacesPlaceholderSplitAcrossRunsAndKeepsFormatOfFirstRun() {
        XSLFTextBox box = textBox(show.createSlide(), "txt", "Stand: ", "{stich", "tag}", " (vorläufig)");
        var runs = box.getTextParagraphs().getFirst().getTextRuns();
        runs.get(1).setBold(true);
        runs.get(1).setFontSize(18.0);

        var result = TextReplacer.replace(box, TextReplacerTest::values);

        assertThat(result.found()).isEqualTo(1);
        assertThat(result.replaced()).isEqualTo(1);
        assertThat(box.getText()).isEqualTo("Stand: 31.10.2026 (vorläufig)");
        assertThat(runs).extracting(XSLFTextRun::getRawText)
                .containsExactly("Stand: ", "31.10.2026", "", " (vorläufig)");
        assertThat(runs.get(1).isBold()).isTrue();
        assertThat(runs.get(1).getFontSize()).isEqualTo(18.0);
        assertThat(runs.getFirst().isBold()).isFalse();
    }

    @Test
    void replacesSeveralPlaceholdersInOneRun() {
        XSLFTextBox box = textBox(show.createSlide(), "txt", "{fonds} per {stichtag}");
        TextReplacer.replace(box, TextReplacerTest::values);
        assertThat(box.getText()).isEqualTo("Global Equity per 31.10.2026");
    }

    @Test
    void leavesUnresolvedPlaceholdersAndOrdinaryBracesUntouched() {
        XSLFTextBox box = textBox(show.createSlide(), "txt", "{unbekannt} { stichtag } {1} {fonds}");
        var result = TextReplacer.replace(box, TextReplacerTest::values);

        assertThat(box.getText()).isEqualTo("{unbekannt} { stichtag } {1} Global Equity");
        assertThat(result.found()).isEqualTo(2);
        assertThat(result.unresolved()).extracting(Placeholder::name).containsExactly("unbekannt");
    }

    @Test
    void parsesFormatInPlaceholder() {
        XSLFTextBox box = textBox(show.createSlide(), "txt", "{stichtag:MMMM yyyy}");
        assertThat(TextReplacer.find(box)).containsExactly(
                new Placeholder("stichtag", "MMMM yyyy", "{stichtag:MMMM yyyy}"));
    }

    @Test
    void lineBreaksAndFieldsSeparateSegmentsAndStayIntact() {
        XSLFTextBox box = textBox(show.createSlide(), "txt", "{fonds}");
        var paragraph = box.getTextParagraphs().getFirst();
        paragraph.addLineBreak();
        paragraph.addNewTextRun().setText("{stichtag}");
        var field = paragraph.getXmlObject().addNewFld();
        field.setId("{B6F15528-21DE-4FAA-801E-634DDDAF4B2B}");
        field.setType("slidenum");
        field.setT("‹#›");

        TextReplacer.replace(box, TextReplacerTest::values);

        assertThat(paragraph.getXmlObject().sizeOfBrArray()).isEqualTo(1);
        assertThat(paragraph.getXmlObject().getFldArray(0).getT()).isEqualTo("‹#›");
        assertThat(box.getText()).startsWith("Global Equity\n31.10.2026");
    }

    @Test
    void replacesInAllParagraphs() {
        XSLFTextBox box = textBox(show.createSlide(), "txt", "{fonds}");
        box.addNewTextParagraph().addNewTextRun().setText("Stichtag {stichtag}");
        TextReplacer.replace(box, TextReplacerTest::values);
        assertThat(box.getText()).isEqualTo("Global Equity\nStichtag 31.10.2026");
    }
}
