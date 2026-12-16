package com.pptupdater.core.binding;

import static com.pptupdater.core.testsupport.TestDecks.textBox;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.config.BindingType;
import com.pptupdater.core.data.QueryResult;
import com.pptupdater.core.format.ValueFormatter;
import com.pptupdater.core.pptx.ShapeIndex;
import com.pptupdater.core.testsupport.TestDecks;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFTextShape;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class TextBinderTest {

    private static final Map<String, Object> PARAMS =
            Map.of("stichtag", LocalDate.of(2026, 10, 31), "fundId", "F001");
    private static final BindingConfig BINDING =
            new BindingConfig("txt", BindingType.TEXT, null, null, null, null, null, false);

    private final XMLSlideShow show = new XMLSlideShow();
    private final BindingReport report = new BindingReport();

    @AfterEach
    void close() throws Exception {
        show.close();
    }

    private void apply(QueryResult result) throws BindingException {
        new TextBinder().apply(ShapeIndex.of(show).find("txt"), BINDING, new BindingData(PARAMS, result),
                new ValueFormatter(), report);
    }

    private static QueryResult result(List<String> columns, Object[]... rows) {
        return new QueryResult(columns, Arrays.stream(rows).map(Arrays::asList).toList());
    }

    @Test
    void replacesParametersAndColumnsAndSurvivesRoundTrip() throws Exception {
        textBox(show.createSlide(), "txt", "{FUND_NAME} ({fundId}), NAV {nav} per {stichtag}");
        textBox(show.createSlide(), "txt", "Stand {stichtag:MMMM yyyy}");

        apply(result(List.of("FUND_NAME", "NAV"), new Object[] {"Global Equity", new BigDecimal("1234.5")}));

        try (var reread = TestDecks.roundTrip(show)) {
            var shapes = ShapeIndex.of(reread).find("txt");
            assertThat(((XSLFTextShape) shapes.get(0).shape()).getText())
                    .isEqualTo("Global Equity (F001), NAV 1.234,50 per 31.10.2026");
            assertThat(((XSLFTextShape) shapes.get(1).shape()).getText()).isEqualTo("Stand Oktober 2026");
        }
        assertThat(report.warnings()).isEmpty();
        assertThat(report.infos()).containsExactly("5 Platzhalter ersetzt in 2 Shapes");
    }

    @Test
    void columnWinsOverParameter() throws Exception {
        XSLFTextShape box = textBox(show.createSlide(), "txt", "{stichtag}");
        apply(result(List.of("STICHTAG"), new Object[] {LocalDate.of(2026, 9, 30)}));
        assertThat(box.getText()).isEqualTo("30.09.2026");
    }

    @Test
    void warnsAboutMultipleRows() throws Exception {
        XSLFTextShape box = textBox(show.createSlide(), "txt", "{name}");
        apply(result(List.of("name"), new Object[] {"A"}, new Object[] {"B"}));
        assertThat(box.getText()).isEqualTo("A");
        assertThat(report.warnings()).containsExactly("Abfrage lieferte 2 Zeilen; nur die erste wird verwendet");
    }

    @Test
    void emptyResultLeavesQueryPlaceholdersButFillsParameters() throws Exception {
        XSLFTextShape box = textBox(show.createSlide(), "txt", "{name} per {stichtag}");
        apply(result(List.of("name")));
        assertThat(box.getText()).isEqualTo("{name} per 31.10.2026");
        assertThat(report.warnings()).containsExactly(
                "Abfrage lieferte keine Zeilen",
                "Platzhalter {name} nicht ersetzt: Abfrage lieferte keine Zeilen");
    }

    @Test
    void reportsEachUnknownPlaceholderOnce() throws Exception {
        textBox(show.createSlide(), "txt", "{fondsId} {fondsId}");
        textBox(show.createSlide(), "txt", "{fondsId} {stichtag:HH:mm}");
        apply(null);
        assertThat(report.warnings()).containsExactly(
                "Platzhalter {fondsId} nicht ersetzt: weder Laufparameter noch Spalte der Abfrage",
                "Platzhalter {stichtag:HH:mm} nicht ersetzt: Ungültiges Datumsformat 'HH:mm'");
    }

    @Test
    void warnsWhenTextHasNoPlaceholders() throws Exception {
        textBox(show.createSlide(), "txt", "Fester Text");
        apply(null);
        assertThat(report.warnings()).containsExactly("Keine Platzhalter im Text gefunden");
    }

    @Test
    void rejectsNonTextShapeWithoutChangingAnything() throws Exception {
        XSLFTextShape box = textBox(show.createSlide(), "txt", "{stichtag}");
        var picture = show.createSlide().createPicture(show.addPicture(
                java.util.Base64.getDecoder().decode(TINY_PNG), org.apache.poi.sl.usermodel.PictureData.PictureType.PNG));
        com.pptupdater.core.testsupport.TestDecks.name(picture, "txt");

        assertThatThrownBy(() -> apply(null))
                .isInstanceOf(BindingException.class)
                .hasMessage("Shape auf Folie 2 enthält keinen Text, sondern ist Bild");
        assertThat(box.getText()).isEqualTo("{stichtag}");
    }

    @Test
    void replacesPlaceholdersInTableCells() throws Exception {
        com.pptupdater.core.testsupport.TestDecks.table(show.createSlide(), "txt",
                new String[] {"Kennzahl", "Stand {stichtag}"}, new String[][] {{"Fonds", "{fundId}"}});

        apply(null);

        try (var reread = TestDecks.roundTrip(show)) {
            var table = (org.apache.poi.xslf.usermodel.XSLFTable) ShapeIndex.of(reread).find("txt").getFirst().shape();
            var rows = com.pptupdater.core.pptx.TableXml.rows(table.getCTTable());
            assertThat(com.pptupdater.core.pptx.TableXml.cellText(rows.get(0).getTcArray(1)))
                    .isEqualTo("Stand 31.10.2026");
            assertThat(com.pptupdater.core.pptx.TableXml.cellText(rows.get(1).getTcArray(1))).isEqualTo("F001");
        }
        assertThat(report.infos()).containsExactly("2 Platzhalter ersetzt");
    }

    @Test
    void replacesPlaceholdersInChartTitle() throws Exception {
        var series = new java.util.LinkedHashMap<String, Double[]>();
        series.put("NAV", new Double[] {1.0});
        com.pptupdater.core.testsupport.TestDecks.chart(show, show.createSlide(), "txt",
                org.apache.poi.xddf.usermodel.chart.ChartTypes.BAR, new String[] {"a"}, series);
        var chart = show.getCharts().getFirst();
        chart.setTitleText("Wertentwicklung bis {stichtag}");

        XMLSlideShow loaded = TestDecks.roundTrip(show);
        new TextBinder().apply(ShapeIndex.of(loaded).find("txt"), BINDING, new BindingData(PARAMS, null),
                new ValueFormatter(), report);

        try (var reread = TestDecks.roundTrip(loaded)) {
            var frame = (org.apache.poi.xslf.usermodel.XSLFGraphicFrame) ShapeIndex.of(reread).find("txt").getFirst()
                    .shape();
            assertThat(frame.getChart().getTitle().getBody().getParagraph(0).getText())
                    .isEqualTo("Wertentwicklung bis 31.10.2026");
        }
        loaded.close();
    }

    /** 1×1-Pixel PNG. */
    static final String TINY_PNG = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==";
}
