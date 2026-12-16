package com.pptupdater.core.binding;

import static com.pptupdater.core.testsupport.TestDecks.chart;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pptupdater.core.config.AxisConfig;
import com.pptupdater.core.config.AxisScale;
import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.config.BindingType;
import com.pptupdater.core.config.ChartMapping;
import com.pptupdater.core.config.DataLabels;
import com.pptupdater.core.data.QueryResult;
import com.pptupdater.core.format.ValueFormatter;
import com.pptupdater.core.pptx.ChartXml;
import com.pptupdater.core.pptx.ShapeIndex;
import com.pptupdater.core.testsupport.TestDecks;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import org.apache.poi.xddf.usermodel.chart.ChartTypes;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFAutoShape;
import org.apache.poi.xslf.usermodel.XSLFChart;
import org.apache.poi.xslf.usermodel.XSLFGraphicFrame;
import org.apache.poi.xslf.usermodel.XSLFPictureShape;
import org.apache.xmlbeans.XmlError;
import org.apache.xmlbeans.XmlObject;
import org.apache.xmlbeans.XmlOptions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Paket I: Achse, Datenbeschriftungen, Zahlenformat, weitere Charttypen, mehrstufige Kategorien, Bilder. */
class ChartImageFeaturesTest {

    private XMLSlideShow show = new XMLSlideShow();
    private final BindingReport report = new BindingReport();

    @AfterEach
    void close() throws Exception {
        show.close();
    }

    private static QueryResult result(List<String> columns, Object[]... rows) {
        return new QueryResult(columns, Arrays.stream(rows).map(Arrays::asList).toList());
    }

    private XMLSlideShow reload() throws Exception {
        XMLSlideShow loaded = TestDecks.roundTrip(show);
        show.close();
        show = loaded;
        return show;
    }

    private static void assertValid(XmlObject xml) {
        List<XmlError> errors = new ArrayList<>();
        boolean valid = xml.validate(new XmlOptions().setErrorListener(errors));
        assertThat(errors).as("Schemafehler").isEmpty();
        assertThat(valid).isTrue();
    }

    private static BindingConfig chartBinding(ChartMapping mapping, AxisConfig axis, DataLabels labels, String format) {
        return new BindingConfig("chart", BindingType.CHART, "db", "SELECT …", mapping, null, null, false, null,
                null, null, null, null, null, null, null, null, null, null, false, null, null, axis, labels, format);
    }

    private XSLFChart chartOf() {
        return ((XSLFGraphicFrame) ShapeIndex.of(show).find("chart").getFirst().shape()).getChart();
    }

    private void applyChart(BindingConfig binding, QueryResult data) throws Exception {
        reload();
        new ChartBinder().apply(ShapeIndex.of(show).find("chart"), binding, new BindingData(Map.of(), data),
                new ValueFormatter(), report);
    }

    private void barChart(ChartTypes type) {
        var series = new LinkedHashMap<String, Double[]>();
        series.put("Wert", new Double[] {1.0, 2.0});
        chart(show, show.createSlide(), "chart", type, new String[] {"A", "B"}, series);
    }

    @Test
    void setsAxisDataLabelsAndNumberFormat() throws Exception {
        barChart(ChartTypes.BAR);
        applyChart(chartBinding(new ChartMapping("k", List.of("wert")), new AxisConfig(0.0, 0.1, 0.02, "0 %"),
                DataLabels.VALUE, "0.0 %"), result(List.of("K", "WERT"), new Object[] {"x", 0.05},
                new Object[] {"y", 0.07}));

        reload();
        var xml = chartOf().getCTChartSpace();
        assertValid(xml);
        var valAx = chartOf().getCTChart().getPlotArea().getValAxArray(0);
        assertThat(valAx.getScaling().getMax().getVal()).isEqualTo(0.1);
        assertThat(valAx.getScaling().getMin().getVal()).isEqualTo(0.0);
        assertThat(valAx.getMajorUnit().getVal()).isEqualTo(0.02);
        assertThat(valAx.getNumFmt().getFormatCode()).isEqualTo("0 %");
        String ser = ChartXml.series(chartOf()).getFirst().xml().xmlText();
        assertThat(ser).contains("showVal val=\"1\"").contains("formatCode=\"0.0 %\"")
                .contains("dLblPos val=\"outEnd\"");
    }

    @Test
    void lineChartLabelsKeepDefaultPosition() throws Exception {
        barChart(ChartTypes.LINE);
        applyChart(chartBinding(new ChartMapping("k", List.of("wert")), null, DataLabels.VALUE, null),
                result(List.of("K", "WERT"), new Object[] {"x", 1}, new Object[] {"y", 2}));

        reload();
        assertThat(ChartXml.series(chartOf()).getFirst().xml().xmlText()).doesNotContain("dLblPos");
    }

    @Test
    void dateAxisShowsFirstAndLastDate() throws Exception {
        TestDecks.dateChart(show, show.createSlide(), "chart", java.time.LocalDate.of(2026, 1, 30),
                new Double[] {100.0, 101.0, 102.0});
        var first = java.time.LocalDate.of(2025, 10, 31);
        var last = java.time.LocalDate.of(2026, 10, 30);

        applyChart(chartBinding(new ChartMapping("d", List.of("wert")), null, null, null),
                result(List.of("D", "WERT"), new Object[] {first, 100}, new Object[] {java.time.LocalDate.of(2026,
                        4, 30), 104}, new Object[] {last, 103}));

        reload();
        var ax = chartOf().getCTChart().getPlotArea().getDateAxArray(0);
        assertValid(ax);
        double min = org.apache.poi.ss.usermodel.DateUtil.getExcelDate(first);
        double max = org.apache.poi.ss.usermodel.DateUtil.getExcelDate(last);
        assertThat(ax.getScaling().getMin().getVal()).isEqualTo(min);
        assertThat(ax.getScaling().getMax().getVal()).isEqualTo(max);
        // 364 Tage in 7 gleichen Abschnitten: erstes und letztes Datum liegen auf einem Hauptstrich
        assertThat(ax.getMajorUnit().getVal()).isEqualTo(52.0);
        assertThat(ax.getMajorTimeUnit().getVal().toString()).isEqualTo("days");
        assertThat(ax.getBaseTimeUnit().getVal().toString()).isEqualTo("days");
        assertThat(report.infos()).anyMatch(m -> m.contains("Datumsachse von 31.10.2025 bis 30.10.2026, 7"));
    }

    @Test
    void scalesAxisFromData() throws Exception {
        barChart(ChartTypes.LINE);
        applyChart(chartBinding(new ChartMapping("k", List.of("wert")),
                new AxisConfig(AxisScale.DATA, null, null, null, "0", null, null, false), null, null),
                result(List.of("K", "WERT"), new Object[] {"x", 95}, new Object[] {"y", 110}));

        reload();
        var valAx = ChartXml.valueAxis(chartOf());
        assertThat(valAx.getScaling().getMin().getVal()).isEqualTo(90.0);
        assertThat(valAx.getScaling().getMax().getVal()).isEqualTo(115.0);
        assertThat(valAx.getMajorUnit().getVal()).isEqualTo(5.0);
        assertThat(valAx.getNumFmt().getFormatCode()).isEqualTo("0");
        assertThat(report.infos()).anyMatch(m -> m.contains("90 bis 115"));
    }

    @Test
    void stackedChartsScaleOnSums() throws Exception {
        var series = new LinkedHashMap<String, Double[]>();
        series.put("A", new Double[] {1.0, 2.0});
        series.put("B", new Double[] {1.0, 2.0});
        chart(show, show.createSlide(), "chart", ChartTypes.BAR, new String[] {"x", "y"}, series);
        reload();
        var bar = chartOf().getCTChart().getPlotArea().getBarChartArray(0);
        (bar.isSetGrouping() ? bar.getGrouping() : bar.addNewGrouping()).setVal(
                org.openxmlformats.schemas.drawingml.x2006.chart.STBarGrouping.STACKED);
        applyChart(chartBinding(new ChartMapping("k", List.of("a", "b")),
                new AxisConfig(AxisScale.DATA, null, null, null, null, 0.0, null, false), null, null),
                result(List.of("K", "A", "B"), new Object[] {"x", 30, 40}, new Object[] {"y", 50, 50}));

        reload();
        // Summen 70 und 100, gestapelt ab 0 → 0–100
        var valAx = ChartXml.valueAxis(chartOf());
        assertThat(valAx.getScaling().getMin().getVal()).isEqualTo(0.0);
        assertThat(valAx.getScaling().getMax().getVal()).isEqualTo(100.0);
    }

    @Test
    void autoRemovesFixedBoundsOfTemplate() throws Exception {
        barChart(ChartTypes.BAR);
        applyChart(chartBinding(new ChartMapping("k", List.of("wert")), new AxisConfig(0.0, 100.0, 10.0, null),
                null, null), result(List.of("K", "WERT"), new Object[] {"x", 1}, new Object[] {"y", 2}));
        applyChart(chartBinding(new ChartMapping("k", List.of("wert")),
                new AxisConfig(AxisScale.AUTO, null, null, null, null, null, null, false), null, null),
                result(List.of("K", "WERT"), new Object[] {"x", 1}, new Object[] {"y", 2}));

        reload();
        var valAx = ChartXml.valueAxis(chartOf());
        assertThat(valAx.getScaling().isSetMin()).isFalse();
        assertThat(valAx.getScaling().isSetMax()).isFalse();
        assertThat(valAx.isSetMajorUnit()).isFalse();
        assertValid(chartOf().getCTChartSpace());
    }

    @Test
    void hidesDataLabelsAndSupportsSurfaceCharts() throws Exception {
        barChart(ChartTypes.SURFACE);
        applyChart(chartBinding(new ChartMapping("k", List.of("wert")), null, DataLabels.NONE, null),
                result(List.of("K", "WERT"), new Object[] {"x", 1}, new Object[] {"y", 2}));
        reload();
        assertThat(ChartXml.series(chartOf()).getFirst().group()).isEqualTo("surfaceChart");
        assertThat(ChartXml.series(chartOf()).getFirst().xml().xmlText()).contains("delete val=\"1\"");
    }

    @Test
    void writesMultiLevelCategoriesWhenTemplateHasThem() throws Exception {
        barChart(ChartTypes.BAR);
        reload();
        // Vorlage auf mehrstufige Kategorien umstellen, wie PowerPoint sie mit zwei Kategorienspalten anlegt
        var cat = ChartXml.series(chartOf()).getFirst().cat();
        cat.unsetStrRef();
        cat.addNewMultiLvlStrRef().setF("Sheet0!$A$2:$B$3");
        applyChart(chartBinding(new ChartMapping("monat", List.of("wert"), null, null, null, "jahr"), null, null,
                null), result(List.of("JAHR", "MONAT", "WERT"), new Object[] {2025, "Dez", 1},
                new Object[] {2026, "Jan", 2}, new Object[] {2026, "Feb", 3}));

        reload();
        var ref = ChartXml.series(chartOf()).getFirst().cat().getMultiLvlStrRef();
        assertThat(ref.getF()).isEqualTo("Sheet0!$A$2:$B$4");
        assertThat(ref.getMultiLvlStrCache().getLvlArray(0).sizeOfPtArray()).isEqualTo(3);
        assertThat(ref.getMultiLvlStrCache().getLvlArray(1).sizeOfPtArray()).isEqualTo(2);
        assertValid(chartOf().getCTChartSpace());
    }

    @Test
    void categoryGroupNeedsMultiLevelTemplate() throws Exception {
        barChart(ChartTypes.BAR);
        assertThatThrownBy(() -> applyChart(chartBinding(new ChartMapping("monat", List.of("wert"), null, null,
                null, "jahr"), null, null, null), result(List.of("JAHR", "MONAT", "WERT"),
                new Object[] {2026, "Jan", 2}))).isInstanceOf(BindingException.class)
                .hasMessageContaining("mehrstufigen Kategorien");
    }

    // --- Blasen- und Kursdiagramme (POI legt sie nicht an: Chart-XML umbauen) --------------------

    private static final String C = "http://schemas.openxmlformats.org/drawingml/2006/chart";

    /** Ersetzt die erste Diagrammgruppe durch {@code xml}; {@code AX1}/{@code AX2} werden die Achsen-IDs. */
    private void replaceGroup(String xml) throws Exception {
        XmlObject group;
        try (var c = ChartXml.series(chartOf()).getFirst().xml().newCursor()) {
            c.toParent();
            group = c.getObject();
        }
        List<String> axes = new ArrayList<>();
        for (XmlObject ax : group.selectPath("declare namespace c='" + C + "' ./c:axId")) {
            try (var c = ax.newCursor()) {
                axes.add(c.getAttributeText(new javax.xml.namespace.QName("val")));
            }
        }
        XmlObject fragment = XmlObject.Factory.parse(xml.replace("AX1", axes.get(0)).replace("AX2", axes.get(1)));
        try (var target = group.newCursor(); var source = fragment.newCursor()) {
            source.toFirstChild();
            source.copyXml(target);
        }
        try (var old = group.newCursor()) {
            old.removeXml();
        }
    }

    @Test
    void fillsBubbleChartWithSizes() throws Exception {
        var series = new LinkedHashMap<String, Double[]>();
        series.put("Rendite", new Double[] {1.0, 2.0});
        chart(show, show.createSlide(), "chart", ChartTypes.SCATTER, new Double[] {1.0, 2.0}, series);
        reload();
        replaceGroup("""
                <c:bubbleChart xmlns:c="%s"><c:varyColors val="0"/><c:ser><c:idx val="0"/><c:order val="0"/>                <c:tx><c:strRef><c:f>Sheet0!$B$1</c:f></c:strRef></c:tx><c:invertIfNegative val="0"/>                <c:xVal><c:numRef><c:f>Sheet0!$A$2:$A$3</c:f></c:numRef></c:xVal>                <c:yVal><c:numRef><c:f>Sheet0!$B$2:$B$3</c:f></c:numRef></c:yVal>                <c:bubbleSize><c:numRef><c:f>Sheet0!$C$2:$C$3</c:f></c:numRef></c:bubbleSize>                <c:bubble3D val="0"/></c:ser><c:bubbleScale val="100"/><c:showNegBubbles val="0"/>                <c:axId val="AX1"/><c:axId val="AX2"/></c:bubbleChart>""".formatted(C));
        applyChart(chartBinding(new ChartMapping("risiko", List.of("rendite"), null, null, "volumen", null), null,
                null, null), result(List.of("RISIKO", "RENDITE", "VOLUMEN"), new Object[] {0.1, 0.05, 120},
                new Object[] {0.2, 0.08, 300}, new Object[] {0.15, 0.06, 80}));

        reload();
        var s = ChartXml.series(chartOf()).getFirst();
        assertThat(s.group()).isEqualTo("bubbleChart");
        assertThat(s.bubbleSize().getNumRef().getF()).isEqualTo("Sheet0!$C$2:$C$4");
        assertThat(s.bubbleSize().getNumRef().getNumCache().sizeOfPtArray()).isEqualTo(3);
        assertThat(s.cat().getNumRef().getNumCache().getPtArray(1).getV()).isEqualTo("0.2");
        assertValid(chartOf().getCTChartSpace());
    }

    @Test
    void fillsStockChart() throws Exception {
        var series = new LinkedHashMap<String, Double[]>();
        series.put("Hoch", new Double[] {3.0, 4.0});
        series.put("Tief", new Double[] {1.0, 2.0});
        series.put("Schluss", new Double[] {2.0, 3.0});
        chart(show, show.createSlide(), "chart", ChartTypes.LINE, new String[] {"A", "B"}, series);
        reload();
        StringBuilder sers = new StringBuilder();
        String[] cols = {"B", "C", "D"};
        for (int i = 0; i < 3; i++) {
            sers.append("<c:ser><c:idx val=\"").append(i).append("\"/><c:order val=\"").append(i)
                    .append("\"/><c:cat><c:strRef><c:f>Sheet0!$A$2:$A$3</c:f></c:strRef></c:cat><c:val><c:numRef>")
                    .append("<c:f>Sheet0!$").append(cols[i]).append("$2:$").append(cols[i])
                    .append("$3</c:f></c:numRef></c:val><c:smooth val=\"0\"/></c:ser>");
        }
        replaceGroup("<c:stockChart xmlns:c=\"" + C + "\">" + sers + "<c:hiLowLines/>"
                + "<c:axId val=\"AX1\"/><c:axId val=\"AX2\"/></c:stockChart>");
        applyChart(chartBinding(new ChartMapping("tag", List.of("hoch", "tief", "schluss")), null, null, null),
                result(List.of("TAG", "HOCH", "TIEF", "SCHLUSS"), new Object[] {"Mo", 10, 8, 9},
                        new Object[] {"Di", 11, 9, 10}, new Object[] {"Mi", 12, 10, 11}));

        reload();
        var all = ChartXml.series(chartOf());
        assertThat(all).extracting(ChartXml.Series::group).containsOnly("stockChart");
        assertThat(all).hasSize(3);
        assertThat(all.get(2).val().getNumRef().getNumCache().sizeOfPtArray()).isEqualTo(3);
        assertValid(chartOf().getCTChartSpace());
    }

    // --- Bilder --------------------------------------------------------------------------------

    private static byte[] png(int w, int h) throws Exception {
        var out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB), "png", out);
        return out.toByteArray();
    }

    private static final String SVG = "<svg xmlns='http://www.w3.org/2000/svg' width='40' height='20'>"
            + "<rect width='40' height='20' fill='#c43e1c'/></svg>";

    private static BindingConfig imageBinding(String shape) {
        return new BindingConfig(shape, BindingType.IMAGE, "db", "SELECT …", null, null, null, false);
    }

    @Test
    void replacesPictureWithSvgAndRemovesOldImage() throws Exception {
        var data = show.addPicture(png(10, 10), org.apache.poi.sl.usermodel.PictureData.PictureType.PNG);
        XSLFPictureShape picture = TestDecks.name(show.createSlide().createPicture(data), "logo");
        picture.setAnchor(new java.awt.Rectangle(10, 10, 100, 100));
        reload();
        new ImageBinder().apply(ShapeIndex.of(show).find("logo"), imageBinding("logo"),
                new BindingData(Map.of(), result(List.of("BILD"), new Object[] {SVG.getBytes(StandardCharsets.UTF_8)})),
                new ValueFormatter(), report);

        reload();
        var replaced = (XSLFPictureShape) ShapeIndex.of(show).find("logo").getFirst().shape();
        assertThat(replaced.getSvgImage()).isNotNull();
        assertThat(replaced.getPictureData().getType()).isEqualTo(
                org.apache.poi.sl.usermodel.PictureData.PictureType.PNG);
        assertThat(replaced.getAnchor().getWidth() / replaced.getAnchor().getHeight()).isEqualTo(2.0);
        // nur noch Vorschau und SVG im Paket, das alte PNG ist entfernt
        assertThat(show.getPictureData()).hasSize(2);
        assertValid(replaced.getXmlObject());
    }

    @Test
    void fillsShapeWithImageAndReadsTiff() throws Exception {
        XSLFAutoShape form = TestDecks.name(show.createSlide().createAutoShape(), "form");
        form.setAnchor(new java.awt.Rectangle(10, 10, 100, 50));
        reload();
        var tiff = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(8, 4, BufferedImage.TYPE_INT_RGB), "tiff", tiff);
        new ImageBinder().apply(ShapeIndex.of(show).find("form"), imageBinding("form"),
                new BindingData(Map.of(), result(List.of("BILD"), new Object[] {tiff.toByteArray()})),
                new ValueFormatter(), report);

        reload();
        var filled = (XSLFAutoShape) ShapeIndex.of(show).find("form").getFirst().shape();
        assertThat(filled.getXmlObject().xmlText()).contains("blipFill").contains("stretch");
        assertValid(filled.getXmlObject());
        assertThat(report.infos()).anyMatch(i -> i.contains("TIFF"));
    }
}
