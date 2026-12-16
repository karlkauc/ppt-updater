package com.pptupdater.core.pptx;

import static com.pptupdater.core.testsupport.TestDecks.name;
import static com.pptupdater.core.testsupport.TestDecks.textBox;
import static org.assertj.core.api.Assertions.assertThat;

import com.pptupdater.core.testsupport.TestDecks;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.junit.jupiter.api.Test;

class ShapeIndexTest {

    @Test
    void findsNamedShapesOnAllSlidesAndInGroups() throws Exception {
        try (var show = new XMLSlideShow()) {
            var slide1 = show.createSlide();
            textBox(slide1, "txt_stichtag", "{stichtag}");
            name(slide1.createTable(2, 2), "tbl_kennzahlen");
            var slide2 = show.createSlide();
            var group = name(slide2.createGroup(), "grp_footer");
            name(group.createTextBox(), "txt_stichtag");

            try (var reread = TestDecks.roundTrip(show)) {
                ShapeIndex index = ShapeIndex.of(reread);

                assertThat(index.find("txt_stichtag")).extracting(NamedShape::slideNumber).containsExactly(1, 2);
                assertThat(index.find("tbl_kennzahlen")).singleElement()
                        .extracting(NamedShape::kind).isEqualTo("Tabelle");
                assertThat(index.find("grp_footer")).singleElement()
                        .extracting(NamedShape::kind).isEqualTo("Gruppe");
                assertThat(index.find("txt_stichtag").getFirst().kind()).isEqualTo("Text");
                assertThat(index.find("gibt_es_nicht")).isEmpty();
                assertThat(index.all().keySet())
                        .containsExactly("txt_stichtag", "tbl_kennzahlen", "grp_footer");
            }
        }
    }

    @Test
    void fallsBackToMasterLayoutsAndNotes() throws Exception {
        try (var show = new XMLSlideShow()) {
            var slide = show.createSlide();
            textBox(slide, "txt_titel", "Titel");
            var master = show.getSlideMasters().getFirst();
            var box = name(master.createTextBox(), "txt_stand");
            box.setText("Stand {stichtag}");
            name(master.createTextBox(), "txt_titel").setText("im Master");
            var notes = show.getNotesSlide(slide);
            name(notes.createTextBox(), "txt_notiz").setText("Quelle: {stichtag}");

            try (var reread = TestDecks.roundTrip(show)) {
                ShapeIndex index = ShapeIndex.of(reread);

                assertThat(index.find("txt_stand")).singleElement().extracting(NamedShape::slideNumber).isEqualTo(0);
                assertThat(index.find("txt_notiz")).singleElement().extracting(NamedShape::slideNumber).isEqualTo(1);
                assertThat(index.find("txt_titel")).as("Folien haben Vorrang").singleElement()
                        .extracting(NamedShape::slideNumber).isEqualTo(1);
                assertThat(index.all()).doesNotContainKeys("txt_stand", "txt_notiz");
            }
        }
    }
}
