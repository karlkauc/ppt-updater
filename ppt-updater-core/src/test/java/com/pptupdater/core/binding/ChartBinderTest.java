package com.pptupdater.core.binding;

import static com.pptupdater.core.testsupport.TestDecks.chart;
import static com.pptupdater.core.testsupport.TestDecks.textBox;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.config.BindingType;
import com.pptupdater.core.config.ChartMapping;
import com.pptupdater.core.data.QueryResult;
import com.pptupdater.core.format.ValueFormatter;
import com.pptupdater.core.pptx.ChartXml;
import com.pptupdater.core.pptx.ShapeIndex;
import com.pptupdater.core.testsupport.ExampleTemplate;
import com.pptupdater.core.testsupport.TestDecks;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.xddf.usermodel.chart.ChartTypes;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFChart;
import org.apache.poi.xslf.usermodel.XSLFGraphicFrame;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class ChartBinderTest {

    private XMLSlideShow show = new XMLSlideShow();
    private final BindingReport report = new BindingReport();

    @AfterEach
    void close() throws Exception {
        show.close();
    }

    // --- Hilfsmittel ---------------------------------------------------------------------------

    private void apply(String shape, String category, List<String> series, QueryResult result)
            throws Exception {
        // Wie im echten Lauf aus einer Datei lesen: neu angelegte Chart-Rahmen kennt POI erst danach
        XMLSlideShow loaded = TestDecks.roundTrip(show);
        show.close();
        show = loaded;
        var binding = new BindingConfig(shape, BindingType.CHART, "db", "SELECT ...",
                new ChartMapping(category, series), null, null, false);
        new ChartBinder().apply(ShapeIndex.of(show).find(shape), binding, new BindingData(Map.of(), result),
                new ValueFormatter(), report);
    }

    private static QueryResult result(List<String> columns, Object[]... rows) {
        return new QueryResult(columns, Arrays.stream(rows).map(Arrays::asList).toList());
    }

    /** Performance-Daten: Datum, NAV, Benchmark. */
    private static QueryResult performance(int months) {
        List<Object[]> rows = new ArrayList<>();
        LocalDate date = LocalDate.of(2026, 1, 31);
        for (int i = 0; i < months; i++) {
            rows.add(new Object[] {date.plusMonths(i).withDayOfMonth(date.plusMonths(i).lengthOfMonth()),
                    new BigDecimal(100 + i + ".5"), new BigDecimal(100 + i)});
        }
        return result(List.of("NAV_DATE", "NAV", "BENCHMARK"), rows.toArray(Object[][]::new));
    }

    /** Schreibt, liest neu ein und liefert den Chart. */
    private XSLFChart reread(String shape) throws Exception {
        XMLSlideShow reread = TestDecks.roundTrip(show);
        show.close();
        show = reread;
        return ((XSLFGraphicFrame) ShapeIndex.of(show).find(shape).getFirst().shape()).getChart();
    }

    private static List<String> catCache(ChartXml.Series s) {
        if (s.cat().isSetStrRef()) {
            return s.cat().getStrRef().getStrCache().getPtList().stream().map(pt -> pt.getV()).toList();
        }
        return s.cat().getNumRef().getNumCache().getPtList().stream().map(pt -> pt.getV()).toList();
    }

    private static List<String> valCache(ChartXml.Series s) {
        return s.val().getNumRef().getNumCache().getPtList().stream()
                .map(pt -> pt.getIdx() + "=" + pt.getV()).toList();
    }

    private static List<Object> column(XSSFSheet sheet, int col, int fromRow, int toRow) {
        List<Object> values = new ArrayList<>();
        for (int r = fromRow; r <= toRow; r++) {
            var row = sheet.getRow(r);
            var cell = row == null ? null : row.getCell(col);
            if (cell == null || cell.getCellType() == CellType.BLANK) {
                values.add(null);
            } else if (cell.getCellType() == CellType.NUMERIC) {
                values.add(cell.getNumericCellValue());
            } else {
                values.add(cell.getStringCellValue());
            }
        }
        return values;
    }

    /**
     * Die eingebettete Arbeitsmappe muss genau ein ZIP-Archiv ohne vorangestellte Bytes sein.
     * POI liest auch eine Datei mit zwei aneinandergehängten Kopien, PowerPoint und LibreOffice
     * nicht. Geprüft wird wie bei {@code unzip}: Das zentrale Verzeichnis endet genau dort, wo der
     * Endeintrag (EOCD) beginnt.
     */
    private static void assertCleanEmbeddedWorkbook(XSLFChart chart) throws Exception {
        var rels = chart.getPackagePart().getRelationshipsByType(
                "http://schemas.openxmlformats.org/officeDocument/2006/relationships/package");
        assertThat(rels.size()).isEqualTo(1);
        byte[] bytes;
        try (var in = chart.getPackagePart().getRelatedPart(rels.getRelationship(0)).getInputStream()) {
            bytes = in.readAllBytes();
        }
        var buf = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        int eocd = -1;
        for (int i = bytes.length - 22; i >= 0; i--) {
            if (buf.getInt(i) == 0x06054b50) {
                eocd = i;
                break;
            }
        }
        assertThat(eocd).as("Endeintrag des ZIP-Archivs").isGreaterThanOrEqualTo(0);
        long cdSize = Integer.toUnsignedLong(buf.getInt(eocd + 12));
        long cdOffset = Integer.toUnsignedLong(buf.getInt(eocd + 16));
        assertThat(cdOffset + cdSize).as("Fremdbytes vor dem ZIP-Archiv").isEqualTo(eocd);
    }

    // --- Tests mit der Beispielvorlage -----------------------------------------------------------

    @Test
    void replacesExternalWorkbookLinksOfSeveralChartsByEmbeddedData() throws Exception {
        show = TestDecks.roundTrip(ExampleTemplate.create());
        // wie Charts, deren Daten in einer Arbeitsmappe auf SharePoint liegen
        for (String name : List.of("chart_performance", "chart_risiko")) {
            XSLFChart chart = ((XSLFGraphicFrame) ShapeIndex.of(show).find(name).getFirst().shape()).getChart();
            var ext = chart.getCTChartSpace().getExternalData();
            var part = chart.getPackagePart();
            var old = part.getRelationship(ext.getId());
            part.removeRelationship(ext.getId());
            var link = part.addExternalRelationship("https://example.sharepoint.com/Daten.xlsm",
                    old.getRelationshipType());
            ext.setId(link.getId());
        }
        apply("chart_performance", "nav_date", List.of("nav", "benchmark"), performance(3));
        var binding = new BindingConfig("chart_risiko", BindingType.CHART, "db", "SELECT ...",
                new ChartMapping("klasse", List.of("anteil")), null, null, false);
        new ChartBinder().apply(ShapeIndex.of(show).find("chart_risiko"), binding, new BindingData(Map.of(),
                result(List.of("klasse", "anteil"), new Object[] {"A", 0.6}, new Object[] {"B", 0.4})),
                new ValueFormatter(), report);

        assertThat(report.infos()).filteredOn(m -> m.contains("externen Arbeitsmappe")).hasSize(2)
                .allSatisfy(m -> assertThat(m).contains("Daten.xlsm"));
        XSLFChart performance = reread("chart_performance");
        XSLFChart risk = ((XSLFGraphicFrame) ShapeIndex.of(show).find("chart_risiko").getFirst().shape()).getChart();
        for (XSLFChart chart : List.of(performance, risk)) {
            var rel = chart.getPackagePart().getRelationship(chart.getCTChartSpace().getExternalData().getId());
            assertThat(rel.getTargetMode()).isEqualTo(org.apache.poi.openxml4j.opc.TargetMode.INTERNAL);
        }
        assertThat(column(performance.getWorkbook().getSheetAt(0), 1, 1, 3)).containsExactly(100.5, 101.5, 102.5);
        assertThat(column(risk.getWorkbook().getSheetAt(0), 1, 1, 2)).containsExactly(0.6, 0.4);
    }

    /** Liniendiagramm mit Text-Kategorien wie ein Chart aus PowerPoint (sechs Monate, zwei Reihen). */
    private static org.apache.poi.xslf.usermodel.XMLSlideShow textCategoryLineChart() throws Exception {
        var deck = new org.apache.poi.xslf.usermodel.XMLSlideShow();
        var series = new java.util.LinkedHashMap<String, Double[]>();
        series.put("NAV", new Double[] {100.0, 101.2, 100.6, 102.4, 103.1, 104.0});
        series.put("Benchmark", new Double[] {100.0, 100.8, 100.9, 101.7, 102.0, 102.9});
        TestDecks.chart(deck, deck.createSlide(), "chart_performance",
                org.apache.poi.xddf.usermodel.chart.ChartTypes.LINE, new String[] {"31.05.2026", "30.06.2026",
                        "31.07.2026", "31.08.2026", "30.09.2026", "31.10.2026"}, series);
        return TestDecks.roundTrip(deck);
    }

    @Test
    void updatesLineChartCacheAndEmbeddedWorkbookWithFewerRows() throws Exception {
        show = textCategoryLineChart();

        apply("chart_performance", "nav_date", List.of("nav", "benchmark"), performance(3));

        XSLFChart chart = reread("chart_performance");
        var series = ChartXml.series(chart);
        assertThat(series).extracting(ChartXml.Series::name).containsExactly("NAV", "Benchmark");
        assertThat(catCache(series.get(0))).containsExactly("31.01.2026", "28.02.2026", "31.03.2026");
        assertThat(valCache(series.get(0))).containsExactly("0=100.5", "1=101.5", "2=102.5");
        assertThat(valCache(series.get(1))).containsExactly("0=100", "1=101", "2=102");
        assertThat(series.get(0).catFormula()).isEqualTo("Sheet0!$A$2:$A$4");
        assertThat(series.get(1).valFormula()).isEqualTo("Sheet0!$C$2:$C$4");

        assertCleanEmbeddedWorkbook(chart);
        XSSFSheet sheet = chart.getWorkbook().getSheetAt(0);
        assertThat(column(sheet, 0, 0, 6)).containsExactly(null, "31.01.2026", "28.02.2026", "31.03.2026",
                null, null, null);
        assertThat(column(sheet, 1, 0, 4)).containsExactly("NAV", 100.5, 101.5, 102.5, null);
        assertThat(column(sheet, 2, 0, 3)).containsExactly("Benchmark", 100.0, 101.0, 102.0);
        assertThat(report.warnings()).isEmpty();
        assertThat(report.infos()).containsExactly("3 Kategorien, 2 Reihe(n) geschrieben");
    }

    @Test
    void extendsLineChartToMoreRows() throws Exception {
        show = textCategoryLineChart();
        apply("chart_performance", "nav_date:MMM yy", List.of("nav", "benchmark"), performance(10));

        XSLFChart chart = reread("chart_performance");
        var series = ChartXml.series(chart);
        assertThat(catCache(series.get(0))).hasSize(10).startsWith("Jan. 26").endsWith("Okt. 26");
        assertThat(series.get(1).valFormula()).isEqualTo("Sheet0!$C$2:$C$11");
        assertThat(column(chart.getWorkbook().getSheetAt(0), 2, 10, 10)).containsExactly(109.0);
    }

    @Test
    void updatesPieChart() throws Exception {
        show = TestDecks.roundTrip(ExampleTemplate.create());
        apply("chart_risiko", "risk_class", List.of("share"), result(List.of("RISK_CLASS", "SHARE"),
                new Object[] {"Niedrig", new BigDecimal("0.30")},
                new Object[] {"Mittel", new BigDecimal("0.50")},
                new Object[] {"Hoch", new BigDecimal("0.15")},
                new Object[] {"Sehr hoch", new BigDecimal("0.05")}));

        XSLFChart chart = reread("chart_risiko");
        assertCleanEmbeddedWorkbook(chart);
        var series = ChartXml.series(chart);
        assertThat(series).singleElement().extracting(ChartXml.Series::group).isEqualTo("pieChart");
        assertThat(catCache(series.getFirst())).containsExactly("Niedrig", "Mittel", "Hoch", "Sehr hoch");
        assertThat(valCache(series.getFirst())).containsExactly("0=0.3", "1=0.5", "2=0.15", "3=0.05");
    }

    // --- weitere Charttypen und Sonderfälle ----------------------------------------------------

    private void barChart(int seriesCount) {
        var series = new LinkedHashMap<String, Double[]>();
        for (int i = 1; i <= seriesCount; i++) {
            series.put("Reihe " + i, new Double[] {1.0, 2.0});
        }
        chart(show, show.createSlide(), "chart", ChartTypes.BAR, new String[] {"A", "B"}, series);
    }

    @Test
    void removesSurplusTemplateSeriesWithWarning() throws Exception {
        barChart(3);
        apply("chart", "jahr", List.of("a", "b"), result(List.of("JAHR", "A", "B"),
                new Object[] {2025, 1, 2}, new Object[] {2026, 3, 4}));

        var series = ChartXml.series(reread("chart"));
        assertThat(series).extracting(ChartXml.Series::name).containsExactly("Reihe 1", "Reihe 2");
        assertThat(catCache(series.getFirst())).containsExactly("2025", "2026");
        assertThat(report.warnings()).containsExactly("Chart hat 3 Reihen, Mapping nennt 2; Reihe(n) [Reihe 3] entfernt");
    }

    @Test
    void addsSeriesBeyondTemplateNamedAfterColumn() throws Exception {
        barChart(1);
        apply("chart", "k", List.of("a", "b"), result(List.of("K", "A", "B"), new Object[] {"x", 1, 2}));

        var chart = reread("chart");
        var series = ChartXml.series(chart);
        assertThat(series).hasSize(2);
        assertThat(series.get(1).name()).isEqualTo("b");
        assertThat(series.get(1).valFormula()).isEqualTo("Sheet0!$C$2:$C$2");
        assertThat(valCache(series.get(1))).containsExactly("0=2");
        assertThat(series.get(1).xml().toString()).doesNotContain("spPr");
        assertThat(chart.getWorkbook().getSheetAt(0).getRow(0).getCell(2).getStringCellValue()).isEqualTo("b");
        assertThat(report.warnings()).isEmpty();
        assertThat(report.infos()).contains("Vorlage hat 1 Reihe(n); ergänzt: [b] mit automatischen Farben");
        assertCleanEmbeddedWorkbook(chart);
    }

    @Test
    void longFormatBuildsSeriesFromData() throws Exception {
        barChart(1);
        applyLong(result(List.of("MONAT", "FONDS", "WERT"),
                new Object[] {"Jan", "F001", 1}, new Object[] {"Jan", "F002", 2},
                new Object[] {"Feb", "F001", 3}, new Object[] {"Mär", "F003", 4}));

        var series = ChartXml.series(reread("chart"));
        assertThat(series).extracting(ChartXml.Series::name).containsExactly("F001", "F002", "F003");
        assertThat(catCache(series.getFirst())).containsExactly("Jan", "Feb", "Mär");
        assertThat(valCache(series.get(0))).containsExactly("0=1", "1=3");
        assertThat(valCache(series.get(1))).containsExactly("0=2");
        assertThat(valCache(series.get(2))).containsExactly("2=4");
        assertThat(reread("chart").getCTChart().getDispBlanksAs().getVal().toString()).isEqualTo("gap");
        assertThat(report.warnings()).isEmpty();
    }

    @Test
    void longFormatRemovesUnusedTemplateSeriesWithoutWarning() throws Exception {
        barChart(3);
        applyLong(result(List.of("MONAT", "FONDS", "WERT"), new Object[] {"Jan", "F001", 1}));

        assertThat(ChartXml.series(reread("chart"))).extracting(ChartXml.Series::name).containsExactly("F001");
        assertThat(report.warnings()).isEmpty();
    }

    @Test
    void longFormatRejectsDuplicateCombination() {
        barChart(1);
        assertThatThrownBy(() -> applyLong(result(List.of("MONAT", "FONDS", "WERT"),
                new Object[] {"Jan", "F001", 1}, new Object[] {"Jan", "F001", 2})))
                .isInstanceOf(BindingException.class)
                .hasMessage("Kategorie 'Jan' und Reihe 'F001' kommen mehrfach vor (Zeile 2)");
    }

    private void applyLong(QueryResult result) throws Exception {
        XMLSlideShow loaded = TestDecks.roundTrip(show);
        show.close();
        show = loaded;
        var binding = new BindingConfig("chart", BindingType.CHART, "db", "SELECT ...",
                new ChartMapping("monat", List.of(), "fonds", "wert"), null, null, false);
        new ChartBinder().apply(ShapeIndex.of(show).find("chart"), binding, new BindingData(Map.of(), result),
                new ValueFormatter(), report);
    }

    @Test
    void writesGapsForNullValues() throws Exception {
        barChart(1);
        apply("chart", "k", List.of("a"), result(List.of("K", "A"),
                new Object[] {"x", 1}, new Object[] {"y", null}, new Object[] {"z", 3}));

        var chart = reread("chart");
        var s = ChartXml.series(chart).getFirst();
        assertThat(valCache(s)).containsExactly("0=1", "2=3");
        assertThat(s.val().getNumRef().getNumCache().getPtCount().getVal()).isEqualTo(3);
        assertThat(column(chart.getWorkbook().getSheetAt(0), 1, 1, 3)).containsExactly(1.0, null, 3.0);
    }

    @Test
    void updatesScatterChartWithNumericXValues() throws Exception {
        var series = new LinkedHashMap<String, Double[]>();
        series.put("Fonds", new Double[] {5.0, 6.0});
        chart(show, show.createSlide(), "chart", ChartTypes.SCATTER, new Double[] {1.0, 2.0}, series);

        apply("chart", "risiko", List.of("rendite"), result(List.of("RISIKO", "RENDITE"),
                new Object[] {new BigDecimal("3.5"), new BigDecimal("4.25")},
                new Object[] {new BigDecimal("7"), new BigDecimal("6")}));

        var s = ChartXml.series(reread("chart")).getFirst();
        assertThat(s.group()).isEqualTo("scatterChart");
        assertThat(catCache(s)).containsExactly("3.5", "7");
        assertThat(valCache(s)).containsExactly("0=4.25", "1=6");
    }

    @Test
    void keepsNumericCategoriesAsExcelDates() throws Exception {
        var series = new LinkedHashMap<String, Double[]>();
        series.put("NAV", new Double[] {1.0, 2.0});
        chart(show, show.createSlide(), "chart", ChartTypes.LINE, new Double[] {46_000.0, 46_030.0}, series);

        apply("chart", "d", List.of("nav"), result(List.of("D", "NAV"),
                new Object[] {LocalDate.of(2026, 10, 31), 1}));

        var chart = reread("chart");
        var s = ChartXml.series(chart).getFirst();
        double serial = DateUtil.getExcelDate(LocalDate.of(2026, 10, 31));
        assertThat(s.numericCategories()).isTrue();
        assertThat(catCache(s)).containsExactly(String.valueOf((long) serial));
        assertThat(column(chart.getWorkbook().getSheetAt(0), 0, 1, 2)).containsExactly(serial, null);
    }

    @Test
    void scatterWithTextXValuesFailsWithoutChanges() throws Exception {
        var series = new LinkedHashMap<String, Double[]>();
        series.put("Fonds", new Double[] {5.0});
        chart(show, show.createSlide(), "chart", ChartTypes.SCATTER, new Double[] {1.0}, series);

        assertThatThrownBy(() -> apply("chart", "name", List.of("v"),
                result(List.of("NAME", "V"), new Object[] {"x", 1})))
                .isInstanceOf(BindingException.class)
                .hasMessage("Punktdiagramm braucht Zahlen oder Datumswerte als X-Werte in Spalte 'name'");
        assertThat(valCache(ChartXml.series(reread("chart")).getFirst())).containsExactly("0=5.0");
    }

    @Test
    void nonNumericValueFailsWithoutChanges() throws Exception {
        barChart(1);
        assertThatThrownBy(() -> apply("chart", "k", List.of("a"),
                result(List.of("K", "A"), new Object[] {"x", 1}, new Object[] {"y", "n/a"})))
                .isInstanceOf(BindingException.class)
                .hasMessage("Wert 'n/a' in Zeile 2, Spalte 'a' ist keine Zahl");
        assertThat(catCache(ChartXml.series(reread("chart")).getFirst())).containsExactly("A", "B");
    }

    @Test
    void missingColumnFails() {
        barChart(1);
        assertThatThrownBy(() -> apply("chart", "k", List.of("fehlt"),
                result(List.of("K", "A"), new Object[] {"x", 1})))
                .isInstanceOf(BindingException.class)
                .hasMessage("Spalte 'fehlt' fehlt im Abfrageergebnis; vorhanden: [K, A]");
    }

    @Test
    void emptyResultLeavesChartUnchanged() throws Exception {
        barChart(1);
        apply("chart", "k", List.of("a"), result(List.of("K", "A")));
        assertThat(catCache(ChartXml.series(reread("chart")).getFirst())).containsExactly("A", "B");
        assertThat(report.warnings()).containsExactly("Abfrage lieferte keine Zeilen; Chart bleibt wie in der Vorlage");
    }

    @Test
    void rejectsShapeThatIsNoChart() {
        textBox(show.createSlide(), "chart", "Text");
        assertThatThrownBy(() -> apply("chart", "k", List.of("a"), result(List.of("K", "A"))))
                .isInstanceOf(BindingException.class)
                .hasMessageStartingWith("Shape auf Folie 1 ist kein unterstützter Chart, sondern Text");
    }
}
