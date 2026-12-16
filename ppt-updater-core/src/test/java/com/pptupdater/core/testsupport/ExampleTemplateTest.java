package com.pptupdater.core.testsupport;

import static org.assertj.core.api.Assertions.assertThat;

import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.config.BindingType;
import com.pptupdater.core.config.ConfigLoader;
import com.pptupdater.core.pptx.NamedShape;
import com.pptupdater.core.pptx.ShapeIndex;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.junit.jupiter.api.Test;

/** Beispielvorlage und Beispielkonfiguration müssen zusammenpassen. */
class ExampleTemplateTest {

    private static final Path EXAMPLES = Path.of("..", "examples");
    private static final Map<BindingType, String> KIND =
            Map.of(BindingType.TEXT, "Text", BindingType.TABLE, "Tabelle", BindingType.CHART, "Chart",
                    BindingType.IMAGE, "Bild");

    @Test
    void everyBindingFindsShapeOfMatchingKind() throws Exception {
        var config = new ConfigLoader().loadPresentation(EXAMPLES.resolve("monatsreport.json"));
        try (InputStream in = Files.newInputStream(config.templatePath()); var show = new XMLSlideShow(in)) {
            ShapeIndex index = ShapeIndex.of(show);
            for (BindingConfig b : config.config().bindings()) {
                if (b.type() == BindingType.SHAPE || b.type() == BindingType.SLIDE) {
                    // Formen sind Autoformen (Art „Text“, weil sie Text aufnehmen können) oder Gruppen
                    assertThat(index.find(b.shape())).as(b.shape()).isNotEmpty();
                    continue;
                }
                assertThat(index.find(b.shape())).as(b.shape()).isNotEmpty()
                        .extracting(NamedShape::kind).containsOnly(KIND.get(b.type()));
            }
            assertThat(index.find("txt_fusszeile")).extracting(NamedShape::slideNumber).containsExactly(2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19);
        }
    }

    @Test
    void showsEveryChartTypeAndAppendsDisclaimer() throws Exception {
        var config = new ConfigLoader().loadPresentation(EXAMPLES.resolve("monatsreport.json"));
        try (InputStream in = Files.newInputStream(config.templatePath()); var show = new XMLSlideShow(in)) {
            var groups = new java.util.TreeSet<String>();
            for (var chart : show.getCharts()) {
                groups.addAll(com.pptupdater.core.pptx.ChartXml.groups(chart));
            }
            assertThat(groups).contains("lineChart", "pieChart", "doughnutChart", "barChart", "areaChart",
                    "bubbleChart", "radarChart", "stockChart", "scatterChart");
        }
        assertThat(config.config().append()).singleElement().satisfies(a ->
                assertThat(EXAMPLES.resolve(a.file())).isRegularFile());
    }

    @Test
    void committedTemplateMatchesGenerator() throws Exception {
        // Neu einlesen: Chart-Rahmen aus addChart kennt POI erst danach
        try (var created = ExampleTemplate.create(); var generated = TestDecks.roundTrip(created)) {
            var expected = ShapeIndex.of(generated).all().keySet();
            try (InputStream in = Files.newInputStream(EXAMPLES.resolve("Monatsreport_Template.pptx"));
                 var committed = new XMLSlideShow(in)) {
                assertThat(ShapeIndex.of(committed).all().keySet())
                        .as("examples/Monatsreport_Template.pptx neu erzeugen: ./gradlew exampleTemplate")
                        .containsExactlyElementsOf(expected);
            }
        }
    }

    @Test
    void templatesAreSchemaValid() throws Exception {
        // PowerPoint repariert ungültige Dateien und leert dabei Folien mit Charts; POI und LibreOffice merken nichts
        try (var created = ExampleTemplate.create(); var generated = TestDecks.roundTrip(created)) {
            assertThat(OoxmlSchema.violations(generated)).as("Generator").isEmpty();
        }
        for (String file : new String[] {"Monatsreport_Template.pptx", "Disclaimer.pptx"}) {
            assertThat(OoxmlSchema.violations(EXAMPLES.resolve(file)))
                    .as("examples/%s neu erzeugen: ./gradlew exampleTemplate", file).isEmpty();
        }
    }
}
