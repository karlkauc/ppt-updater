package com.pptupdater.core.binding;

import static com.pptupdater.core.testsupport.TestDecks.chart;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.config.BindingType;
import com.pptupdater.core.config.ChartMapping;
import com.pptupdater.core.config.ColorConfig;
import com.pptupdater.core.data.QueryResult;
import com.pptupdater.core.format.ValueFormatter;
import com.pptupdater.core.pptx.ChartXml;
import com.pptupdater.core.pptx.ShapeIndex;
import com.pptupdater.core.testsupport.ExampleTemplate;
import com.pptupdater.core.testsupport.TestDecks;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.poi.xddf.usermodel.chart.ChartTypes;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFChart;
import org.apache.poi.xslf.usermodel.XSLFGraphicFrame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** CI colors in charts: palette for new series, color per series name and per category. */
class ChartColorsTest {

    private static final ColorConfig CI = new ColorConfig(
            linked("ci-blue", "003366", "ci-orange", "E87722", "ci-gray", "8C8C8C"),
            List.of("ci-blue", "ci-orange", "ci-gray"),
            Map.of("Benchmark", "ci-gray"),
            Map.of("High", "C00000"));

    private XMLSlideShow show = new XMLSlideShow();
    private final BindingReport report = new BindingReport();

    @AfterEach
    void close() throws Exception {
        show.close();
    }

    private static Map<String, String> linked(String... pairs) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put(pairs[i], pairs[i + 1]);
        }
        return map;
    }

    private static QueryResult result(List<String> columns, Object[]... rows) {
        return new QueryResult(columns, Arrays.stream(rows).map(Arrays::asList).toList());
    }

    private void apply(String shape, BindingConfig binding, QueryResult result, ColorConfig colors) throws Exception {
        XMLSlideShow loaded = TestDecks.roundTrip(show);
        show.close();
        show = loaded;
        new ChartBinder().apply(ShapeIndex.of(show).find(shape), binding,
                new BindingData(Map.of(), result, null, colors), new ValueFormatter(), report);
    }

    private XSLFChart reread(String shape) throws Exception {
        XMLSlideShow reread = TestDecks.roundTrip(show);
        show.close();
        show = reread;
        return ((XSLFGraphicFrame) ShapeIndex.of(show).find(shape).getFirst().shape()).getChart();
    }

    private void chartWith(ChartTypes type, String... seriesNames) {
        var series = new LinkedHashMap<String, Double[]>();
        for (String name : seriesNames) {
            series.put(name, new Double[] {1.0, 2.0});
        }
        chart(show, show.createSlide(), "chart", type, new String[] {"A", "B"}, series);
    }

    private static BindingConfig longForm(Map<String, String> seriesColors) {
        return new BindingConfig("chart", BindingType.CHART, "db", "SELECT ...",
                new ChartMapping("monat", List.of(), "fund", "wert"), null, null, false, null, null, seriesColors,
                null);
    }

    /** Color of the fill or line of a series from the XML, otherwise {@code null}. */
    private static String fill(ChartXml.Series s) {
        String xml = s.xml().xmlText();
        int spPr = xml.indexOf("spPr");
        if (spPr < 0) {
            return null;
        }
        int at = xml.indexOf("srgbClr val=\"", spPr);
        return at < 0 ? null : xml.substring(at + 13, at + 19);
    }

    @Test
    void newSeriesGetPaletteColorsInOrderAndNamedSeriesTheirOwnColor() throws Exception {
        chartWith(ChartTypes.BAR, "Vorlage");
        apply("chart", longForm(Map.of()), result(List.of("MONAT", "FUND", "WERT"),
                new Object[] {"Jan", "F001", 1}, new Object[] {"Jan", "F002", 2},
                new Object[] {"Jan", "F003", 3}, new Object[] {"Jan", "Benchmark", 4}), CI);

        var series = ChartXml.series(reread("chart"));
        assertThat(series).extracting(ChartXml.Series::name).containsExactly("F001", "F002", "F003", "Benchmark");
        // the first series comes from the template and keeps its formatting; new series: palette by position
        assertThat(fill(series.get(1))).isEqualTo("E87722");
        assertThat(fill(series.get(2))).isEqualTo("8C8C8C");
        // a fixed color per series name takes precedence
        assertThat(fill(series.get(3))).isEqualTo("8C8C8C");
        assertThat(report.infos()).anyMatch(i -> i.contains("mit Farben der Palette"))
                .contains("CI-Farben: 3 Reihe(n), 0 Datenpunkt(e)");
    }

    @Test
    void bindingColorsOverrideFileAndApplyToTemplateSeries() throws Exception {
        chartWith(ChartTypes.BAR, "Vorlage");
        apply("chart", longForm(Map.of("F001", "ci-orange", "benchmark", "112233")),
                result(List.of("MONAT", "FUND", "WERT"), new Object[] {"Jan", "F001", 1},
                        new Object[] {"Jan", "Benchmark", 2}), CI);

        var series = ChartXml.series(reread("chart"));
        assertThat(fill(series.get(0))).isEqualTo("E87722");
        // case does not matter; the binding overrides colors.json
        assertThat(fill(series.get(1))).isEqualTo("112233");
    }

    @Test
    void lineSeriesGetLineColor() throws Exception {
        chartWith(ChartTypes.LINE, "NAV", "Benchmark");
        var binding = new BindingConfig("chart", BindingType.CHART, "db", "SELECT ...",
                new ChartMapping("k", List.of("nav", "benchmark")), null, null, false);
        apply("chart", binding, result(List.of("K", "NAV", "BENCHMARK"), new Object[] {"x", 1, 2}), CI);

        var benchmark = ChartXml.series(reread("chart")).get(1);
        String xml = benchmark.xml().xmlText();
        assertThat(xml).contains("ln");
        assertThat(xml.substring(xml.indexOf(":ln"))).contains("srgbClr val=\"8C8C8C\"");
    }

    @Test
    void pieCategoriesGetTheirColorAsDataPoints() throws Exception {
        show = TestDecks.roundTrip(ExampleTemplate.create());
        var binding = new BindingConfig("chart_risk", BindingType.CHART, "db", "SELECT ...",
                new ChartMapping("risk_class", List.of("share")), null, null, false, null, null, null,
                Map.of("Low", "ci-blue"));
        apply("chart_risk", binding, result(List.of("RISK_CLASS", "SHARE"),
                new Object[] {"Low", new BigDecimal("0.3")}, new Object[] {"High", new BigDecimal("0.7")}), CI);

        var series = ChartXml.series(reread("chart_risk")).getFirst();
        String xml = series.xml().xmlText();
        assertThat(xml).containsPattern("dPt>\\s*<c:idx val=\"0\"/>[\\s\\S]*?003366");
        assertThat(xml).containsPattern("dPt>\\s*<c:idx val=\"1\"/>[\\s\\S]*?C00000");
        assertThat(report.infos()).contains("CI-Farben: 0 Reihe(n), 2 Datenpunkt(e)");
    }

    @Test
    void unknownColorNameFailsWithoutChanges() throws Exception {
        chartWith(ChartTypes.BAR, "Vorlage");
        assertThatThrownBy(() -> apply("chart", longForm(Map.of("F001", "ci-purple")),
                result(List.of("MONAT", "FUND", "WERT"), new Object[] {"Jan", "F001", 1}), CI))
                .isInstanceOf(BindingException.class)
                .hasMessage("Farbe 'ci-purple' ist nicht in colors.json definiert");
        assertThat(ChartXml.series(reread("chart"))).extracting(ChartXml.Series::name).containsExactly("Vorlage");
    }

    @Test
    void withoutColorsNewSeriesKeepAutomaticColors() throws Exception {
        chartWith(ChartTypes.BAR, "Vorlage");
        apply("chart", longForm(Map.of()), result(List.of("MONAT", "FUND", "WERT"),
                new Object[] {"Jan", "F001", 1}, new Object[] {"Jan", "F002", 2}), ColorConfig.EMPTY);

        assertThat(fill(ChartXml.series(reread("chart")).get(1))).isNull();
    }
}
