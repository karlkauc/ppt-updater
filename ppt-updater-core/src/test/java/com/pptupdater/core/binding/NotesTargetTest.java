package com.pptupdater.core.binding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pptupdater.core.config.AppendConfig;
import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.config.BindingType;
import com.pptupdater.core.config.ConfigValidator;
import com.pptupdater.core.config.DataSourcesConfig;
import com.pptupdater.core.config.ParameterType;
import com.pptupdater.core.config.PresentationConfig;
import com.pptupdater.core.config.SlideMode;
import com.pptupdater.core.config.TextTarget;
import com.pptupdater.core.format.ValueFormatter;
import com.pptupdater.core.pptx.ShapeIndex;
import com.pptupdater.core.testsupport.TestDecks;
import java.util.List;
import java.util.Map;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFTextShape;
import org.junit.jupiter.api.Test;

class NotesTargetTest {

    @Test
    void replacesPlaceholdersInSpeakerNotesOfTheShapesSlide() throws Exception {
        try (XMLSlideShow show = new XMLSlideShow()) {
            var slide = show.createSlide();
            TestDecks.textBox(slide, "txt_titel", "Titel {fonds}");
            var notes = show.getNotesSlide(slide);
            notes.getPlaceholderDetails(org.apache.poi.sl.usermodel.Placeholder.BODY);
            XSLFTextShape body = notes.getShapes().stream().filter(XSLFTextShape.class::isInstance)
                    .map(XSLFTextShape.class::cast).filter(t -> t.getPlaceholderDetails().getPlaceholder()
                            == org.apache.poi.sl.usermodel.Placeholder.BODY).findFirst().orElseThrow();
            body.setText("Sprechen über {fonds}");
            try (XMLSlideShow loaded = TestDecks.roundTrip(show)) {
                var binding = new BindingConfig("txt_titel", BindingType.TEXT, null, null, null, null, null, false,
                        null, null, null, null, null, TextTarget.NOTES);
                BindingReport report = new BindingReport();
                new TextBinder().apply(ShapeIndex.of(loaded).find("txt_titel"), binding,
                        new BindingData(Map.of("fonds", "Global Equity"), null), new ValueFormatter(), report);

                var s = loaded.getSlides().getFirst();
                assertThat(s.getNotes().getShapes()).filteredOn(XSLFTextShape.class::isInstance)
                        .map(t -> ((XSLFTextShape) t).getText()).contains("Sprechen über Global Equity");
                // das Shape selbst bleibt unverändert
                assertThat(((XSLFTextShape) ShapeIndex.of(loaded).find("txt_titel").getFirst().shape()).getText())
                        .isEqualTo("Titel {fonds}");
                assertThat(report.infos()).contains("1 Platzhalter ersetzt");
            }
        }
    }

    @Test
    void validatesModeTargetAndAppend() {
        var config = new PresentationConfig("p", "t.pptx", "out.pptx", Map.of("stichtag", ParameterType.DATE),
                List.of(new BindingConfig("a", BindingType.TEXT, null, null, null, null, null, false, null, null,
                                null, null, SlideMode.HIDE, null),
                        new BindingConfig("b", BindingType.SLIDE, "db", "SELECT 1", null, null, null, false, null,
                                null, null, null, null, TextTarget.NOTES)),
                null, null, null, List.of(new AppendConfig("", "1-x")));
        List<String> problems = new ConfigValidator().validate(config, new DataSourcesConfig(List.of()));
        assertThat(problems).anyMatch(p -> p.contains("'mode' gilt nur für Folien-Bindings"))
                .anyMatch(p -> p.contains("'target' gilt nur für Text-Bindings"))
                .anyMatch(p -> p.contains("'file' fehlt"))
                .anyMatch(p -> p.contains("'slides' ungültig"));
    }

    @Test
    void appendSelection() {
        assertThat(new AppendConfig("x", "1-2, 4").selection(5)).containsExactly(1, 2, 4);
        assertThat(new AppendConfig("x", null).selection(3)).containsExactly(1, 2, 3);
        assertThatThrownBy(() -> new AppendConfig("x", "4").selection(3)).hasMessageContaining("ungültig");
    }
}
