package com.pptupdater.core.pptx;

import static org.assertj.core.api.Assertions.assertThat;

import com.pptupdater.core.testsupport.TestDecks;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFTextShape;
import org.junit.jupiter.api.Test;

class SlideCopiesTest {

    @Test
    void keepsLineBreaksOfCopiedSlides() throws Exception {
        try (XMLSlideShow show = new XMLSlideShow()) {
            var box = TestDecks.textBox(show.createSlide(), "txt", "Titel");
            box.getTextParagraphs().getFirst().addLineBreak();
            box.getTextParagraphs().getFirst().addNewTextRun().setText("zweite Zeile");
            try (XMLSlideShow reread = TestDecks.roundTrip(show)) {
                var copy = SlideCopies.copy(reread, reread.getSlides().getFirst());
                String xml = ((XSLFTextShape) copy.getShapes().getFirst()).getXmlObject().xmlText();
                assertThat(xml).contains("<a:br").doesNotContainPattern("<a:r>(?:(?!</a:r>).)*?<a:rPr[^>]*/></a:r>");
                try (XMLSlideShow again = TestDecks.roundTrip(reread)) {
                    var shape = (XSLFTextShape) again.getSlides().get(1).getShapes().getFirst();
                    assertThat(shape.getText()).isEqualTo("Titel\nzweite Zeile");
                }
            }
        }
    }

    @Test
    void refreshesCachedSlideNumbers() throws Exception {
        try (XMLSlideShow show = new XMLSlideShow()) {
            var box = TestDecks.textBox(show.createSlide(), "nr", "x");
            var p = box.getTextParagraphs().getFirst().getXmlObject();
            var field = p.addNewFld();
            field.setId("{355F9927-066A-4E42-B902-7FE3DF2732F9}");
            field.setType("slidenum");
            field.setT("7");
            try (XMLSlideShow reread = TestDecks.roundTrip(show)) {
                SlideCopies.copy(reread, reread.getSlides().getFirst());
                SlideCopies.refreshSlideNumbers(reread);
                try (XMLSlideShow again = TestDecks.roundTrip(reread)) {
                    for (int i = 0; i < 2; i++) {
                        var xml = again.getSlides().get(i).getXmlObject().xmlText();
                        assertThat(xml).contains("type=\"slidenum\"").contains("<a:t>" + (i + 1) + "</a:t>");
                    }
                }
            }
        }
    }
}
