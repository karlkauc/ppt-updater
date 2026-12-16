package com.pptupdater.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.sql.DriverManager;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFTextBox;
import org.junit.jupiter.api.Test;
import org.openxmlformats.schemas.presentationml.x2006.main.CTShape;

/** Prüft, dass POI und H2 im Klassenpfad funktionieren. */
class ToolchainSmokeTest {

    @Test
    void poiCanWriteAndReadNamedShape() throws Exception {
        byte[] bytes;
        try (var show = new XMLSlideShow(); var out = new ByteArrayOutputStream()) {
            XSLFTextBox box = show.createSlide().createTextBox();
            ((CTShape) box.getXmlObject()).getNvSpPr().getCNvPr().setName("txt_as_of_date");
            box.setText("{asOfDate}");
            show.write(out);
            bytes = out.toByteArray();
        }
        try (var show = new XMLSlideShow(new ByteArrayInputStream(bytes))) {
            var shape = show.getSlides().getFirst().getShapes().getFirst();
            assertThat(shape.getShapeName()).isEqualTo("txt_as_of_date");
        }
    }

    @Test
    void h2InMemoryDatabaseIsAvailable() throws Exception {
        try (var con = DriverManager.getConnection("jdbc:h2:mem:smoke");
             var rs = con.createStatement().executeQuery("SELECT 42")) {
            assertThat(rs.next()).isTrue();
            assertThat(rs.getInt(1)).isEqualTo(42);
        }
    }
}
