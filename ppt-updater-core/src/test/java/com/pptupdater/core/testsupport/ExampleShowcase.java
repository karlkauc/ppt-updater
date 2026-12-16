package com.pptupdater.core.testsupport;

import static com.pptupdater.core.testsupport.ExampleTemplate.ACCENT;
import static com.pptupdater.core.testsupport.ExampleTemplate.DARK;
import static com.pptupdater.core.testsupport.ExampleTemplate.FONT;
import static com.pptupdater.core.testsupport.ExampleTemplate.GREY;
import static com.pptupdater.core.testsupport.ExampleTemplate.LIGHT;
import static com.pptupdater.core.testsupport.ExampleTemplate.align;
import static com.pptupdater.core.testsupport.ExampleTemplate.background;
import static com.pptupdater.core.testsupport.ExampleTemplate.footer;
import static com.pptupdater.core.testsupport.ExampleTemplate.heading;
import static com.pptupdater.core.testsupport.ExampleTemplate.line;
import static com.pptupdater.core.testsupport.ExampleTemplate.nameLastGraphicFrame;
import static com.pptupdater.core.testsupport.ExampleTemplate.rect;
import static com.pptupdater.core.testsupport.ExampleTemplate.style;
import static com.pptupdater.core.testsupport.ExampleTemplate.text;
import static com.pptupdater.core.testsupport.TestDecks.name;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.util.Locale;
import javax.imageio.ImageIO;
import org.apache.poi.sl.usermodel.PictureData;
import org.apache.poi.sl.usermodel.Placeholder;
import org.apache.poi.sl.usermodel.ShapeType;
import org.apache.poi.sl.usermodel.TableCell.BorderEdge;
import org.apache.poi.sl.usermodel.TextParagraph.TextAlign;
import org.apache.poi.sl.usermodel.VerticalAlignment;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xddf.usermodel.XDDFColor;
import org.apache.poi.xddf.usermodel.XDDFShapeProperties;
import org.apache.poi.xddf.usermodel.XDDFSolidFillProperties;
import org.apache.poi.xddf.usermodel.chart.AxisCrosses;
import org.apache.poi.xddf.usermodel.chart.AxisPosition;
import org.apache.poi.xddf.usermodel.chart.BarDirection;
import org.apache.poi.xddf.usermodel.chart.BarGrouping;
import org.apache.poi.xddf.usermodel.chart.ChartTypes;
import org.apache.poi.xddf.usermodel.chart.Grouping;
import org.apache.poi.xddf.usermodel.chart.LegendPosition;
import org.apache.poi.xddf.usermodel.chart.MarkerStyle;
import org.apache.poi.xddf.usermodel.chart.RadarStyle;
import org.apache.poi.xddf.usermodel.chart.ScatterStyle;
import org.apache.poi.xddf.usermodel.chart.XDDFAreaChartData;
import org.apache.poi.xddf.usermodel.chart.XDDFBarChartData;
import org.apache.poi.xddf.usermodel.chart.XDDFCategoryAxis;
import org.apache.poi.xddf.usermodel.chart.XDDFChartAxis;
import org.apache.poi.xddf.usermodel.chart.XDDFChartData;
import org.apache.poi.xddf.usermodel.chart.XDDFDateAxis;
import org.apache.poi.xddf.usermodel.chart.XDDFDataSource;
import org.apache.poi.xddf.usermodel.chart.XDDFDataSourcesFactory;
import org.apache.poi.xddf.usermodel.chart.XDDFDoughnutChartData;
import org.apache.poi.xddf.usermodel.chart.XDDFLineChartData;
import org.apache.poi.xddf.usermodel.chart.XDDFNumericalDataSource;
import org.apache.poi.xddf.usermodel.chart.XDDFRadarChartData;
import org.apache.poi.xddf.usermodel.chart.XDDFScatterChartData;
import org.apache.poi.xddf.usermodel.chart.XDDFValueAxis;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFAutoShape;
import org.apache.poi.xslf.usermodel.XSLFChart;
import org.apache.poi.xslf.usermodel.XSLFSlide;
import org.apache.poi.xslf.usermodel.XSLFTable;
import org.apache.poi.xslf.usermodel.XSLFTableCell;
import org.apache.poi.xslf.usermodel.XSLFTableRow;
import org.apache.poi.xslf.usermodel.XSLFTextBox;
import org.apache.poi.xslf.usermodel.XSLFTextParagraph;
import org.apache.poi.xslf.usermodel.XSLFTextShape;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.xmlbeans.XmlCursor;
import org.apache.xmlbeans.XmlException;
import org.apache.xmlbeans.XmlObject;
import org.openxmlformats.schemas.drawingml.x2006.chart.CTMultiLvlStrData;
import org.openxmlformats.schemas.drawingml.x2006.chart.CTMultiLvlStrRef;
import org.openxmlformats.schemas.drawingml.x2006.chart.CTPlotArea;
import org.openxmlformats.schemas.drawingml.x2006.chart.STTimeUnit;

/**
 * Folien 6 bis 14 der Beispielvorlage: zeigen alle Chart-Typen (Ring, Balken, lange Form, Kombi mit zweiter Achse,
 * mehrstufige Kategorien, gestapelte Fläche, Blase, Netz, Kurs, Punkt), Tabellenarten (verbundene Zellen,
 * Summenzeile, Folgefolien, Spalten aus den Daten), Folien-Bindings (je Anteilsklasse, nur bei Bedarf), Bild,
 * Link und Sprechernotizen. Dazu die Anhangsfolie {@value #DISCLAIMER}.
 *
 * <p>Alle Werte sind Platzhalterdaten; der Lauf ersetzt sie.
 */
final class ExampleShowcase {

    /** Datei mit der Folie, die {@code append} in {@code monatsreport.json} anhängt. */
    static final String DISCLAIMER = "Disclaimer.pptx";

    private static final Color DARK_BLUE = new Color(0x1F, 0x4E, 0x79);
    private static final Color ORANGE = new Color(0xE0, 0x7A, 0x2E);
    private static final Color GRID = new Color(0xD9, 0xDE, 0xE5);
    private static final String C = "http://schemas.openxmlformats.org/drawingml/2006/chart";
    private static final String A = "http://schemas.openxmlformats.org/drawingml/2006/main";
    private static final String[] MONTHS = {"Mai 26", "Jun 26", "Jul 26", "Aug 26", "Sep 26", "Okt 26"};

    private ExampleShowcase() {
    }

    /** Eigenständige Präsentation mit einer Hinweisfolie, die der Lauf am Ende anhängt. */
    static XMLSlideShow disclaimer() {
        XMLSlideShow show = new XMLSlideShow();
        show.setPageSize(new Dimension(960, 540));
        XSLFSlide slide = show.createSlide();
        background(slide, DARK);
        text(slide, "titel", new Rectangle(60, 60, 840, 50), "Wichtige Hinweise", 28, Color.WHITE, true);
        XSLFTextBox box = text(slide, "txt_disclaimer", new Rectangle(60, 130, 840, 300),
                "Diese Präsentation dient ausschließlich der Information und stellt kein Angebot und keine "
                        + "Anlageempfehlung dar.", 16, new Color(0xCF, 0xE3, 0xEE), false);
        box.setWordWrap(true);
        paragraph(box, "Frühere Wertentwicklungen sind kein verlässlicher Indikator für künftige Ergebnisse. "
                + "Maßgeblich sind allein der Verkaufsprospekt und das Basisinformationsblatt.", 16,
                new Color(0xCF, 0xE3, 0xEE));
        paragraph(box, "Diese Folie wird zentral gepflegt und bei jedem Lauf angehängt (append).", 12,
                new Color(0x9F, 0xB8, 0xCC));
        return show;
    }

    // --- Performanceübersicht: Tabelle je Anteilsklasse, Wertentwicklung seit Auflage ---------------

    static void performanceOverviewSlide(XMLSlideShow show, XSLFSlide slide) {
        heading(slide, "Performanceübersicht");
        XSLFTable table = name(slide.createTable(), "tbl_performance");
        table.setAnchor(new Rectangle(60, 88, 840, 0));
        row(table, new String[] {"Anteilsklasse", "Auflage", "1 Monat", "3 Monate", "lfd. Jahr", "1 Jahr",
                "seit Auflage", "p. a."}, 24, DARK, Color.WHITE, true, 11, 1);
        for (String label : new String[] {"Anteilsklasse", "Benchmark"}) {
            row(table, new String[] {label, "01.01.2021", "0,0 %", "0,0 %", "0,0 %", "0,0 %", "0,0 %", "0,0 %"},
                    22, LIGHT, DARK, false, 11, 1);
        }
        int[] widths = {220, 100, 85, 85, 90, 85, 90, 85};
        for (int c = 0; c < widths.length; c++) {
            table.setColumnWidth(c, widths[c]);
        }
        com.pptupdater.core.pptx.TableXml.updateFrameHeight(table);

        label(slide, 60, 222, "Wertentwicklung seit Auflage (Klasse A, Basis 100)");
        XSLFChart chart = chart(show, slide, "chart_seit_beginn", 60, 248, 840, 218);
        dateLineChart(chart, new LocalDate[] {LocalDate.of(2021, 1, 4), LocalDate.of(2022, 1, 3),
                LocalDate.of(2023, 1, 2), LocalDate.of(2024, 1, 2), LocalDate.of(2025, 1, 2),
                LocalDate.of(2026, 1, 2)}, "dd.mm.yy", true, new String[] {"Fonds", "Benchmark"},
                new Color[] {ACCENT, GREY}, new Double[][] {{100.0, 112.0, 98.0, 110.0, 121.0, 128.0},
                        {100.0, 110.0, 95.0, 107.0, 116.0, 122.0}});
        chart.getOrAddLegend().setPosition(LegendPosition.RIGHT);
        caption(slide, "Performancetabelle mit einer Zeile je Anteilsklasse und Benchmark, negative Werte rot · "
                + "Linienchart mit Datumsachse über die ganze Historie (tägliche Werte)");
        footer(slide);
    }

    // --- Performance-Contribution: Top/Flop und Summe je Anlageklasse ----------------------------

    static void contributionSlide(XMLSlideShow show, XSLFSlide slide) {
        heading(slide, "Performance-Contribution seit Jahresbeginn");
        label(slide, 60, 88, "Größte positive Beiträge");
        label(slide, 500, 88, "Größte negative Beiträge");
        for (String[] spec : new String[][] {{"tbl_contribution_top", "60"}, {"tbl_contribution_flop", "500"}}) {
            XSLFTable table = name(slide.createTable(), spec[0]);
            table.setAnchor(new Rectangle(Integer.parseInt(spec[1]), 118, 400, 0));
            row(table, new String[] {"Position", "Ø Gewicht", "Rendite", "Beitrag"}, 24, DARK, Color.WHITE, true,
                    11, 1);
            for (int i = 1; i <= 5; i++) {
                row(table, new String[] {"Position " + i, "0,0 %", "0,0 %", "0,00 %"}, 22, LIGHT, DARK, false, 11, 1);
            }
            table.setColumnWidth(0, 160);
            table.setColumnWidth(1, 80);
            table.setColumnWidth(2, 80);
            table.setColumnWidth(3, 80);
            com.pptupdater.core.pptx.TableXml.updateFrameHeight(table);
        }
        label(slide, 60, 262, "Beitrag je Anlageklasse");
        contributionChart(show, slide);
        caption(slide, "Zwei Tabellen aus derselben Tabelle der Datenbank (sortiert und auf fünf Zeilen begrenzt) · "
                + "Balken mit Summe je Anlageklasse (GROUP BY) und Datenbeschriftungen");
        footer(slide);
    }

    private static void contributionChart(XMLSlideShow show, XSLFSlide slide) {
        XSLFChart bars = chart(show, slide, "chart_contribution", 60, 288, 840, 178);
        XDDFCategoryAxis y = bars.createCategoryAxis(AxisPosition.LEFT);
        XDDFValueAxis x = bars.createValueAxis(AxisPosition.BOTTOM);
        x.setCrosses(AxisCrosses.AUTO_ZERO);
        x.getOrAddMajorGridProperties().setLineProperties(line(GRID, 0.75));
        y.setTickLabelPosition(org.apache.poi.xddf.usermodel.chart.AxisTickLabelPosition.LOW);
        XDDFBarChartData data = (XDDFBarChartData) bars.createData(ChartTypes.BAR, y, x);
        data.setBarDirection(BarDirection.BAR);
        data.setGapWidth(50);
        series(bars, data, cats(bars, new String[] {"Anleihen", "Aktien"}, 0), new Double[] {0.002, 0.03},
                "Beitrag", 1, ACCENT, false);
        bars.plot(data);
    }

    // --- Anlageklassen im Zeitablauf: gestapelte Säulen auf 100 % ----------------------------------

    static void assetHistorySlide(XMLSlideShow show, XSLFSlide slide) {
        heading(slide, "Anlageklassen im Zeitablauf");
        XSLFChart chart = chart(show, slide, "chart_assetklassen_verlauf", 60, 88, 840, 375);
        XDDFCategoryAxis x = chart.createCategoryAxis(AxisPosition.BOTTOM);
        XDDFValueAxis y = chart.createValueAxis(AxisPosition.LEFT);
        y.setCrosses(AxisCrosses.AUTO_ZERO);
        y.setNumberFormat("0 %");
        y.getOrAddMajorGridProperties().setLineProperties(line(GRID, 0.75));
        XDDFBarChartData data = (XDDFBarChartData) chart.createData(ChartTypes.BAR, x, y);
        data.setBarDirection(BarDirection.COL);
        data.setBarGrouping(BarGrouping.PERCENT_STACKED);
        data.setOverlap((byte) 100);
        data.setGapWidth(40);
        XDDFDataSource<String> c = cats(chart, MONTHS, 0);
        series(chart, data, c, new Double[] {0.5, 0.5, 0.5, 0.5, 0.5, 0.5}, "Anlageklasse A", 1, ACCENT, false);
        series(chart, data, c, new Double[] {0.5, 0.5, 0.5, 0.5, 0.5, 0.5}, "Anlageklasse B", 2, DARK_BLUE,
                false);
        chart.plot(data);
        chart.getOrAddLegend().setPosition(LegendPosition.RIGHT);
        caption(slide, "Zu 100 % gestapelte Säulen in langer Form: eine Reihe je Anlageklasse aus den Daten, Farben aus "
                + "der Palette");
        footer(slide);
    }

    // --- Positionierung Anleihen: Kennzahlen, Rating, Laufzeit, Währungen ---------------------------

    static void bondSlide(XMLSlideShow show, XSLFSlide slide) {
        heading(slide, "Positionierung Anleihen und Währungen");
        XSLFTable table = name(slide.createTable(), "tbl_anleihen_kennzahlen");
        table.setAnchor(new Rectangle(60, 92, 290, 0));
        row(table, new String[] {"Kennzahl", "Wert"}, 24, DARK, Color.WHITE, true, 12, 1);
        for (int i = 1; i <= 5; i++) {
            row(table, new String[] {"Kennzahl " + i, "0,0"}, 22, LIGHT, DARK, false, 12, 1);
        }
        table.setColumnWidth(0, 190);
        table.setColumnWidth(1, 100);
        com.pptupdater.core.pptx.TableXml.updateFrameHeight(table);

        label(slide, 60, 240, "Rating");
        XSLFChart ratings = chart(show, slide, "chart_anleihen_rating", 50, 266, 300, 201);
        XDDFDoughnutChartData pie = (XDDFDoughnutChartData) ratings.createData(ChartTypes.DOUGHNUT, null, null);
        pie.setVaryColors(true);
        pie.setHoleSize(50);
        pie.addSeries(cats(ratings, new String[] {"AAA", "AA", "A"}, 0),
                nums(ratings, new Double[] {0.5, 0.3, 0.2}, 1)).setTitle("Anteil", ratings.setSheetTitle("Anteil", 1));
        ratings.plot(pie);
        ratings.getOrAddLegend().setPosition(LegendPosition.RIGHT);

        label(slide, 380, 88, "Restlaufzeit (Anteil am Anleihenvermögen)");
        XSLFChart maturity = chart(show, slide, "chart_anleihen_laufzeit", 380, 114, 520, 158);
        XDDFCategoryAxis mx = maturity.createCategoryAxis(AxisPosition.BOTTOM);
        XDDFValueAxis my = maturity.createValueAxis(AxisPosition.LEFT);
        my.setCrosses(AxisCrosses.AUTO_ZERO);
        my.getOrAddMajorGridProperties().setLineProperties(line(GRID, 0.75));
        XDDFBarChartData columns = (XDDFBarChartData) maturity.createData(ChartTypes.BAR, mx, my);
        columns.setBarDirection(BarDirection.COL);
        columns.setGapWidth(60);
        series(maturity, columns, cats(maturity, new String[] {"bis 1 Jahr", "1–3 Jahre", "3–5 Jahre"}, 0),
                new Double[] {0.2, 0.5, 0.3}, "Anteil", 1, DARK_BLUE, false);
        maturity.plot(columns);

        label(slide, 380, 282, "Währungen (Anteil am Fondsvermögen)");
        XSLFChart currencies = chart(show, slide, "chart_waehrungen", 380, 308, 520, 159);
        XDDFCategoryAxis cy = currencies.createCategoryAxis(AxisPosition.LEFT);
        XDDFValueAxis cx = currencies.createValueAxis(AxisPosition.BOTTOM);
        cx.setCrosses(AxisCrosses.AUTO_ZERO);
        cx.getOrAddMajorGridProperties().setLineProperties(line(GRID, 0.75));
        XDDFBarChartData bars = (XDDFBarChartData) currencies.createData(ChartTypes.BAR, cy, cx);
        bars.setBarDirection(BarDirection.BAR);
        bars.setGapWidth(50);
        series(currencies, bars, cats(currencies, new String[] {"USD", "EUR"}, 0), new Double[] {0.4, 0.6},
                "Anteil", 1, ACCENT, false);
        currencies.plot(bars);

        caption(slide, "Kennzahlen als Text aus der Datenbank · Ring nach Rating mit Farben je Kategorie · Säulen und "
                + "Balken aus derselben Tabelle, je Chart ein anderer Filter (dimension)");
        footer(slide);
    }

    // --- Anhang: Transaktionen über mehrere Folien ------------------------------------------------

    static void transactionsSlide(XSLFSlide slide) {
        text(slide, "titel_transaktionen", new Rectangle(60, 30, 840, 50),
                "Anhang: Transaktionen der letzten drei Monate ({seite}/{seiten})", 24, DARK, true);
        XSLFTable table = name(slide.createTable(), "tbl_transaktionen");
        table.setAnchor(new Rectangle(60, 88, 840, 0));
        row(table, new String[] {"Datum", "Art", "Position", "ISIN", "Stück/Nominale", "Kurs", "Gegenwert EUR"},
                24, DARK, Color.WHITE, true, 11, 4);
        row(table, new String[] {"01.01.2026", "Kauf", "Position", "XX0000000000", "0", "0,00", "0,00"}, 22, LIGHT,
                DARK, false, 11, 4);
        int[] widths = {90, 70, 220, 130, 120, 90, 120};
        for (int c = 0; c < widths.length; c++) {
            table.setColumnWidth(c, widths[c]);
        }
        com.pptupdater.core.pptx.TableXml.updateFrameHeight(table);
        caption(slide, "Lange Liste über mehrere Folien (rowsPerSlide) mit Seitenzahl im Titel · Verkäufe mit "
                + "negativem Gegenwert rot");
        footer(slide);
    }

    // --- Ring und Balken -------------------------------------------------------------------

    static void allocationSlide(XMLSlideShow show, XSLFSlide slide) {
        heading(slide, "Allokation");
        label(slide, 60, "Anlageklassen");
        label(slide, 500, "Sektoren gegen Benchmark");

        XSLFChart ring = chart(show, slide, "chart_assetklassen", 60, 125, 400, 335);
        String[] classes = {"Aktien", "Anleihen", "Liquidität"};
        XDDFDoughnutChartData donut = (XDDFDoughnutChartData) ring.createData(ChartTypes.DOUGHNUT, null, null);
        donut.setVaryColors(true);
        donut.setHoleSize(55);
        donut.addSeries(cats(ring, classes, 0), nums(ring, new Double[] {0.7, 0.2, 0.1}, 1))
                .setTitle("Anteil", ring.setSheetTitle("Anteil", 1));
        ring.plot(donut);
        ring.getOrAddLegend().setPosition(LegendPosition.RIGHT);

        XSLFChart bars = chart(show, slide, "chart_sektoren", 500, 125, 400, 335);
        XDDFCategoryAxis y = bars.createCategoryAxis(AxisPosition.LEFT);
        XDDFValueAxis x = bars.createValueAxis(AxisPosition.BOTTOM);
        x.setCrosses(AxisCrosses.AUTO_ZERO);
        x.getOrAddMajorGridProperties().setLineProperties(line(GRID, 0.75));
        XDDFBarChartData data = (XDDFBarChartData) bars.createData(ChartTypes.BAR, y, x);
        data.setBarDirection(BarDirection.BAR);
        data.setBarGrouping(BarGrouping.CLUSTERED);
        data.setGapWidth(60);
        String[] sectors = {"Sektor C", "Sektor B", "Sektor A"};
        XDDFDataSource<String> c = cats(bars, sectors, 0);
        series(bars, data, c, new Double[] {0.2, 0.3, 0.5}, "Fonds", 1, ACCENT, false);
        series(bars, data, c, new Double[] {0.25, 0.3, 0.45}, "Benchmark", 2, GREY, false);
        bars.plot(data);
        bars.getOrAddLegend().setPosition(LegendPosition.BOTTOM);

        caption(slide, "Ring mit Farben je Kategorie aus farben.json · Balken mit Datenbeschriftungen und Achse aus "
                + "den Daten");
        footer(slide);
    }

    // --- lange Form und Kombi-Chart --------------------------------------------------------

    static void comparisonSlide(XMLSlideShow show, XSLFSlide slide) {
        heading(slide, "Vergleich und Mittelflüsse");
        label(slide, 60, "Fonds, Benchmark und Peergroup (Index)");

        XSLFChart lines = chart(show, slide, "chart_vergleich", 60, 125, 420, 320);
        XDDFCategoryAxis x = lines.createCategoryAxis(AxisPosition.BOTTOM);
        XDDFValueAxis y = lines.createValueAxis(AxisPosition.LEFT);
        y.setCrosses(AxisCrosses.AUTO_ZERO);
        y.getOrAddMajorGridProperties().setLineProperties(line(GRID, 0.75));
        XDDFLineChartData data = (XDDFLineChartData) lines.createData(ChartTypes.LINE, x, y);
        series(lines, data, cats(lines, MONTHS, 0), new Double[] {100.0, 101.0, 100.5, 102.0, 102.5, 103.0},
                "Fonds", 1, ACCENT, true);
        lines.plot(data);
        lines.getOrAddLegend().setPosition(LegendPosition.BOTTOM);

        // Kombi: Säulen an der linken, Linie an der rechten Achse
        label(slide, 500, "Mittelflüsse und Fondsvolumen in Mio. EUR");
        XSLFChart combo = chart(show, slide, "chart_mittelfluesse", 500, 125, 400, 320);
        XDDFCategoryAxis bx = combo.createCategoryAxis(AxisPosition.BOTTOM);
        // Beschriftung unten am Rand, nicht an der Nulllinie zwischen negativen Säulen
        bx.setTickLabelPosition(org.apache.poi.xddf.usermodel.chart.AxisTickLabelPosition.LOW);
        XDDFValueAxis by = combo.createValueAxis(AxisPosition.LEFT);
        by.setCrosses(AxisCrosses.AUTO_ZERO);
        by.getOrAddMajorGridProperties().setLineProperties(line(GRID, 0.75));
        XDDFDataSource<String> c = cats(combo, MONTHS, 0);
        XDDFBarChartData flows = (XDDFBarChartData) combo.createData(ChartTypes.BAR, bx, by);
        flows.setBarDirection(BarDirection.COL);
        series(combo, flows, c, new Double[] {5.0, -2.0, 8.0, 3.0, -1.0, 6.0}, "Nettomittelfluss", 1, ACCENT,
                false);
        combo.plot(flows);
        XDDFCategoryAxis lx = combo.createCategoryAxis(AxisPosition.BOTTOM);
        lx.setVisible(false);
        XDDFValueAxis ly = combo.createValueAxis(AxisPosition.RIGHT);
        ly.setCrosses(AxisCrosses.MAX);
        lx.crossAxis(ly);
        ly.crossAxis(lx);
        XDDFLineChartData volume = (XDDFLineChartData) combo.createData(ChartTypes.LINE, lx, ly);
        series(combo, volume, c, new Double[] {400.0, 398.0, 406.0, 409.0, 408.0, 414.0}, "Fondsvolumen", 2,
                DARK_BLUE, true);
        combo.plot(volume);
        combo.getOrAddLegend().setPosition(LegendPosition.BOTTOM);

        text(slide, "txt_quelle", new Rectangle(60, 448, 840, 22),
                "Quelle: Fondsbuchhaltung. Hinweise für den Vortrag stehen in den Notizen dieser Folie.",
                11, GREY, false);
        notes(show, slide, "Für den Vortrag: Der Fonds hat in zwölf Monaten {fonds:+0.0;-0.0} Indexpunkte "
                + "gewonnen, die Benchmark {benchmark:+0.0;-0.0}.");
        caption(slide, "Lange Form: Reihen entstehen aus den Daten · Kombi-Chart mit zweiter Achse · Sprechernotizen mit "
                + "aktuellen Zahlen");
        footer(slide);
    }

    // --- mehrstufige Kategorien und gestapelte Fläche ---------------------------------------

    static void monthlySlide(XMLSlideShow show, XSLFSlide slide) {
        heading(slide, "Monatsrenditen und Volumen");
        label(slide, 60, "Monatsrenditen (Jahr über Monat)");
        label(slide, 520, "Volumen je Anteilsklasse in Mio. EUR");

        XSLFChart columns = chart(show, slide, "chart_monatsrenditen", 60, 125, 440, 335);
        XDDFCategoryAxis x = columns.createCategoryAxis(AxisPosition.BOTTOM);
        // Monate unten am Rand, nicht an der Nulllinie in den negativen Säulen
        x.setTickLabelPosition(org.apache.poi.xddf.usermodel.chart.AxisTickLabelPosition.LOW);
        XDDFValueAxis y = columns.createValueAxis(AxisPosition.LEFT);
        y.setCrosses(AxisCrosses.AUTO_ZERO);
        y.getOrAddMajorGridProperties().setLineProperties(line(GRID, 0.75));
        String[] months = {"Nov", "Dez", "Jan", "Feb", "Mär", "Apr"};
        String[] years = {"2025", null, "2026", null, null, null};
        XDDFBarChartData data = (XDDFBarChartData) columns.createData(ChartTypes.BAR, x, y);
        data.setBarDirection(BarDirection.COL);
        data.setBarGrouping(BarGrouping.CLUSTERED);
        // Kategorien in Spalte B, Jahre in Spalte A (wie PowerPoint mit zwei Kategorienspalten)
        XDDFDataSource<String> c = cats(columns, months, 1);
        series(columns, data, c, new Double[] {0.01, -0.005, 0.012, 0.004, -0.008, 0.015}, "Fonds", 2, ACCENT,
                false);
        series(columns, data, c, new Double[] {0.008, -0.002, 0.01, 0.003, -0.006, 0.011}, "Benchmark", 3, GREY,
                false);
        columns.plot(data);
        multiLevelCategories(columns, years, months);
        columns.getOrAddLegend().setPosition(LegendPosition.BOTTOM);

        XSLFChart area = chart(show, slide, "chart_volumen", 520, 125, 380, 335);
        XDDFCategoryAxis ax = area.createCategoryAxis(AxisPosition.BOTTOM);
        XDDFValueAxis ay = area.createValueAxis(AxisPosition.LEFT);
        ay.setCrosses(AxisCrosses.AUTO_ZERO);
        ay.getOrAddMajorGridProperties().setLineProperties(line(GRID, 0.75));
        XDDFAreaChartData stacked = (XDDFAreaChartData) area.createData(ChartTypes.AREA, ax, ay);
        stacked.setGrouping(Grouping.STACKED);
        XDDFDataSource<String> ac = cats(area, MONTHS, 0);
        series(area, stacked, ac, new Double[] {250.0, 255.0, 258.0, 262.0, 266.0, 270.0}, "Klasse A", 1, ACCENT,
                false);
        series(area, stacked, ac, new Double[] {160.0, 162.0, 165.0, 166.0, 170.0, 172.0}, "Klasse I", 2,
                DARK_BLUE, false);
        area.plot(stacked);
        area.getOrAddLegend().setPosition(LegendPosition.BOTTOM);

        caption(slide, "Säulen mit zweistufigen Kategorien und Achse aus den Daten · gestapelte Fläche: die dritte Klasse "
                + "kommt mit dem Lauf hinzu (Farbe aus der Palette)");
        footer(slide);
    }

    // --- Blase und Netz --------------------------------------------------------------------

    static void riskProfileSlide(XMLSlideShow show, XSLFSlide slide) {
        heading(slide, "Risiko, Rendite und Profil");
        label(slide, 60, "Peergroup: Volatilität, Rendite 1 Jahr, Volumen");
        label(slide, 520, "Profil (1 bis 5)");

        XSLFChart bubbles = chart(show, slide, "chart_risiko_rendite", 60, 125, 440, 335);
        XDDFValueAxis x = bubbles.createValueAxis(AxisPosition.BOTTOM);
        XDDFValueAxis y = bubbles.createValueAxis(AxisPosition.LEFT);
        x.setTitle("Volatilität");
        x.setNumberFormat("0 %");
        y.setTitle("Rendite 1 Jahr");
        y.setCrosses(AxisCrosses.AUTO_ZERO);
        y.getOrAddMajorGridProperties().setLineProperties(line(GRID, 0.75));
        double[] vol = {0.12, 0.15, 0.18};
        double[] ret = {0.05, 0.08, 0.06};
        double[] size = {300, 600, 200};
        XDDFScatterChartData scatter = (XDDFScatterChartData) bubbles.createData(ChartTypes.SCATTER, x, y);
        scatter.addSeries(XDDFDataSourcesFactory.fromArray(box(vol),
                        bubbles.formatRange(new CellRangeAddress(1, vol.length, 0, 0)), 0),
                nums(bubbles, box(ret), 1)).setTitle("Rendite 1 Jahr", bubbles.setSheetTitle("Rendite 1 Jahr", 1));
        bubbles.plot(scatter);
        XSSFSheet sheet = sheet(bubbles);
        sheet.getRow(0).createCell(2).setCellValue("Volumen");
        for (int i = 0; i < size.length; i++) {
            sheet.getRow(i + 1).createCell(2).setCellValue(size[i]);
        }
        String s = sheet.getSheetName();
        replaceGroup(bubbles, """
                <c:bubbleChart xmlns:c="%1$s" xmlns:a="%2$s"><c:varyColors val="0"/><c:ser><c:idx val="0"/>\
                <c:order val="0"/><c:tx>%3$s</c:tx><c:spPr><a:solidFill><a:srgbClr val="2E86AB"><a:alpha val="75000"/>\
                </a:srgbClr></a:solidFill><a:ln><a:solidFill><a:srgbClr val="FFFFFF"/></a:solidFill></a:ln></c:spPr>\
                <c:invertIfNegative val="0"/><c:xVal>%4$s</c:xVal><c:yVal>%5$s</c:yVal>\
                <c:bubbleSize>%6$s</c:bubbleSize><c:bubble3D val="0"/></c:ser><c:bubbleScale val="50"/>\
                <c:showNegBubbles val="0"/><c:axId val="%7$d"/><c:axId val="%8$d"/></c:bubbleChart>""".formatted(
                C, A, strRef(s + "!$B$1", "Rendite 1 Jahr"), numRef(s + "!$A$2:$A$4", vol),
                numRef(s + "!$B$2:$B$4", ret), numRef(s + "!$C$2:$C$4", size), x.getId(), y.getId()));

        XSLFChart radar = chart(show, slide, "chart_profil", 520, 125, 380, 335);
        XDDFCategoryAxis rx = radar.createCategoryAxis(AxisPosition.BOTTOM);
        XDDFValueAxis ry = radar.createValueAxis(AxisPosition.LEFT);
        ry.getOrAddMajorGridProperties().setLineProperties(line(GRID, 0.75));
        XDDFRadarChartData profile = (XDDFRadarChartData) radar.createData(ChartTypes.RADAR, rx, ry);
        profile.setStyle(RadarStyle.MARKER);
        String[] dims = {"Rendite", "Risiko", "Liquidität", "Nachhaltigkeit", "Kosten", "Streuung"};
        XDDFDataSource<String> rc = cats(radar, dims, 0);
        series(radar, profile, rc, new Double[] {3.0, 3.0, 3.0, 3.0, 3.0, 3.0}, "Fonds", 1, ACCENT, true);
        series(radar, profile, rc, new Double[] {2.5, 3.5, 2.5, 3.5, 2.5, 3.5}, "Benchmark", 2, GREY, true);
        radar.plot(profile);
        radar.getOrAddLegend().setPosition(LegendPosition.BOTTOM);

        caption(slide, "Blasendiagramm mit Größe aus einer dritten Spalte · Netzdiagramm mit Farbe je Reihe im "
                + "Binding");
        footer(slide);
    }

    // --- Kurs und Punkt -------------------------------------------------------------------

    static void priceSlide(XMLSlideShow show, XSLFSlide slide) {
        heading(slide, "Kursspanne und Gleichlauf");
        label(slide, 60, "Hoch, Tief und Schluss der letzten Handelstage");
        label(slide, 520, "Monatsrendite Fonds (Y) gegen Benchmark (X)");

        XSLFChart stock = chart(show, slide, "chart_kurs", 60, 125, 440, 335);
        XDDFCategoryAxis x = stock.createCategoryAxis(AxisPosition.BOTTOM);
        XDDFValueAxis y = stock.createValueAxis(AxisPosition.LEFT);
        y.setCrosses(AxisCrosses.AUTO_ZERO);
        y.getOrAddMajorGridProperties().setLineProperties(line(GRID, 0.75));
        String[] days = {"Mo", "Di", "Mi", "Do", "Fr"};
        double[] high = {101, 102, 101.5, 103, 102.5};
        double[] low = {99, 100, 99.5, 101, 100.5};
        double[] close = {100.5, 101.5, 100, 102.5, 101};
        XDDFLineChartData data = (XDDFLineChartData) stock.createData(ChartTypes.LINE, x, y);
        XDDFDataSource<String> c = cats(stock, days, 0);
        String[] titles = {"Hoch", "Tief", "Schluss"};
        double[][] values = {high, low, close};
        for (int i = 0; i < 3; i++) {
            series(stock, data, c, box(values[i]), titles[i], i + 1, DARK, true);
        }
        stock.plot(data);
        String s = sheet(stock).getSheetName();
        StringBuilder sers = new StringBuilder();
        for (int i = 0; i < 3; i++) {
            String col = String.valueOf((char) ('B' + i));
            String marker = i == 2
                    ? "<c:marker><c:symbol val=\"dash\"/><c:size val=\"9\"/><c:spPr><a:solidFill>"
                    + "<a:srgbClr val=\"E07A2E\"/></a:solidFill><a:ln><a:noFill/></a:ln></c:spPr></c:marker>"
                    : "<c:marker><c:symbol val=\"none\"/></c:marker>";
            sers.append("<c:ser><c:idx val=\"").append(i).append("\"/><c:order val=\"").append(i)
                    .append("\"/><c:tx>").append(strRef(s + "!$" + col + "$1", titles[i]))
                    .append("</c:tx><c:spPr><a:ln w=\"28575\"><a:noFill/></a:ln></c:spPr>").append(marker)
                    .append("<c:cat>").append(strRefList(s + "!$A$2:$A$6", days)).append("</c:cat><c:val>")
                    .append(numRef(s + "!$" + col + "$2:$" + col + "$6", values[i]))
                    .append("</c:val><c:smooth val=\"0\"/></c:ser>");
        }
        replaceGroup(stock, "<c:stockChart xmlns:c=\"" + C + "\" xmlns:a=\"" + A + "\">" + sers
                + "<c:hiLowLines><c:spPr><a:ln w=\"22225\"><a:solidFill><a:srgbClr val=\"1F3A5F\"/></a:solidFill>"
                + "</a:ln></c:spPr></c:hiLowLines><c:axId val=\"" + x.getId() + "\"/><c:axId val=\"" + y.getId()
                + "\"/></c:stockChart>");
        stock.getOrAddLegend().setPosition(LegendPosition.BOTTOM);

        XSLFChart points = chart(show, slide, "chart_streuung", 520, 125, 380, 335);
        XDDFValueAxis px = points.createValueAxis(AxisPosition.BOTTOM);
        XDDFValueAxis py = points.createValueAxis(AxisPosition.LEFT);
        px.setTitle("Benchmark");
        px.setNumberFormat("0.0 %");
        py.setNumberFormat("0.0 %");
        py.setTitle("Fonds");
        py.setCrosses(AxisCrosses.AUTO_ZERO);
        px.setCrosses(AxisCrosses.AUTO_ZERO);
        // Achsen kreuzen bei 0, Beschriftungen aber am Rand statt mitten zwischen den Punkten
        px.setTickLabelPosition(org.apache.poi.xddf.usermodel.chart.AxisTickLabelPosition.LOW);
        py.setTickLabelPosition(org.apache.poi.xddf.usermodel.chart.AxisTickLabelPosition.LOW);
        py.getOrAddMajorGridProperties().setLineProperties(line(GRID, 0.75));
        XDDFScatterChartData scatter = (XDDFScatterChartData) points.createData(ChartTypes.SCATTER, px, py);
        scatter.setStyle(ScatterStyle.MARKER);
        var s1 = (XDDFScatterChartData.Series) scatter.addSeries(XDDFDataSourcesFactory.fromArray(
                        new Double[] {-0.01, 0.0, 0.01, 0.02}, points.formatRange(new CellRangeAddress(1, 4, 0, 0)),
                        0), nums(points, new Double[] {-0.012, 0.001, 0.011, 0.018}, 1));
        s1.setTitle("Monatsrendite", points.setSheetTitle("Monatsrendite", 1));
        s1.setSmooth(false);
        s1.setMarkerStyle(MarkerStyle.CIRCLE);
        s1.setMarkerSize((short) 8);
        XDDFShapeProperties props = new XDDFShapeProperties();
        props.setFillProperties(solid(ACCENT));
        var noLine = new org.apache.poi.xddf.usermodel.XDDFLineProperties();
        noLine.setFillProperties(new org.apache.poi.xddf.usermodel.XDDFNoFillProperties());
        props.setLineProperties(noLine);
        s1.setShapeProperties(props);
        points.plot(scatter);
        // Punkte in der Akzentfarbe (sonst Standardfarbe des Programms, z. B. Hellblau in LibreOffice)
        var marker = points.getCTChart().getPlotArea().getScatterChartArray(0).getSerArray(0).getMarker();
        var markerSp = marker.isSetSpPr() ? marker.getSpPr() : marker.addNewSpPr();
        markerSp.addNewSolidFill().addNewSrgbClr().setVal(new byte[] {(byte) ACCENT.getRed(),
                (byte) ACCENT.getGreen(), (byte) ACCENT.getBlue()});
        markerSp.addNewLn().addNewSolidFill().addNewSrgbClr().setVal(new byte[] {(byte) 0xFF, (byte) 0xFF,
                (byte) 0xFF});

        caption(slide, "Kursdiagramm (Hoch-Tief-Linien, Schluss als Strich) · Punktdiagramm mit Zahlen als X-Werte");
        footer(slide);
    }

    // --- Tabelle mit verbundenen Zellen, Summenzeile und Folgefolien -----------------------

    static void positionsSlide(XSLFSlide slide) {
        text(slide, "titel_positionen", new Rectangle(60, 30, 840, 50),
                "Bestand nach Anlageklassen ({seite}/{seiten})", 28, DARK, true);
        XSLFTable table = name(slide.createTable(), "tbl_positionen");
        table.setAnchor(new Rectangle(60, 88, 840, 0));
        String[] header = {"Anlageklasse", "Position", "ISIN", "Gewicht", "Marktwert Mio. EUR"};
        row(table, header, 24, DARK, Color.WHITE, true, 12);
        row(table, new String[] {"Aktien", "Position", "XX0000000000", "0,0 %", "0,0"}, 22, LIGHT, DARK, false, 11);
        row(table, new String[] {"Anleihen", "Position", "XX0000000000", "0,0 %", "0,0"}, 22, LIGHT, DARK, false,
                11);
        row(table, new String[] {"Summe ({anzahl} Positionen)", "", "", "{weight:0.0 %}",
                "{market_value:#,##0.0}"}, 24, new Color(0xCF, 0xDB, 0xE6), DARK, true, 11);
        table.setColumnWidth(0, 170);
        table.setColumnWidth(1, 280);
        table.setColumnWidth(2, 150);
        table.setColumnWidth(3, 100);
        table.setColumnWidth(4, 140);
        com.pptupdater.core.pptx.TableXml.updateFrameHeight(table);
        caption(slide, "Gleiche Anlageklassen verbunden · Summenzeile je Folie · Regeln: fett ab 5 %, ganze Zeile grau "
                + "ohne ESG · höchstens 12 Zeilen je Folie, dann Folgefolie");
        footer(slide);
    }

    // --- Tabelle mit Spalten aus den Daten (CSV) -------------------------------------------

    static void yearlyReturnsSlide(XSLFSlide slide) {
        heading(slide, "Jahresrenditen in %");
        XSLFTable table = name(slide.createTable(), "tbl_jahresrenditen");
        table.setAnchor(new Rectangle(60, 100, 840, 0));
        row(table, new String[] {"Anteilsklasse", "Jahr", "Jahr"}, 30, DARK, Color.WHITE, true);
        row(table, new String[] {"Klasse", "0,0", "0,0"}, 28, LIGHT, DARK, false);
        table.setColumnWidth(0, 360);
        table.setColumnWidth(1, 240);
        table.setColumnWidth(2, 240);
        com.pptupdater.core.pptx.TableXml.updateFrameHeight(table);
        text(slide, "txt_hinweis_csv", new Rectangle(60, 300, 840, 60),
                "Die Werte kommen aus einer CSV-Datei (Datenquelle „renditen“). Je Jahr entsteht eine Spalte, die "
                        + "Kopfzeile trägt die Spaltennamen der Abfrage; negative Werte sind rot.", 14, GREY, false)
                .setWordWrap(true);
        caption(slide, "Spalten nach dem Ergebnis (dynamicColumns) · Datenquelle CSV · Regeln auf Spalten der Daten");
        footer(slide);
    }

    // --- eine Folie je Anteilsklasse mit Logo, Link und Ziel aus festen Werten ----------------

    static void shareClassSlide(XMLSlideShow show, XSLFSlide slide) {
        XSLFTextBox title = text(slide, "txt_klasse", new Rectangle(60, 30, 620, 90), "Anteilsklasse {share_class}",
                28, DARK, true);
        title.setWordWrap(true);
        paragraph(title, "ISIN {isin} · Währung {currency} · laufende Kosten {ter:0.00 %} · Mindestanlage "
                + "{min_investment:#,##0} {currency}", 14, GREY);

        var picture = slide.createPicture(show.addPicture(placeholderLogo(), PictureData.PictureType.PNG));
        name(picture, "img_logo");
        picture.setAnchor(new Rectangle(700, 35, 200, 67));

        text(slide, "txt_rendite_klasse", new Rectangle(60, 150, 620, 50),
                "Rendite seit Jahresbeginn: {return_ytd:+0.0 %;-0.0 %}", 24, DARK, true);
        text(slide, "txt_ziel", new Rectangle(60, 205, 620, 40),
                "Renditeziel p. a.: {ziel:0.0 %} · Risikoklasse (SRI) {sri} von 7", 16, DARK, false);

        XSLFAutoShape badge = name(slide.createAutoShape(), "badge_absicherung");
        badge.setShapeType(ShapeType.ROUND_RECT);
        badge.setAnchor(new Rectangle(720, 115, 180, 34));
        badge.setFillColor(ORANGE);
        badge.setLineColor(ORANGE);
        shapeText(badge, "Währungsgesichert", 13);

        XSLFAutoShape button = name(slide.createAutoShape(), "btn_factsheet");
        button.setShapeType(ShapeType.ROUND_RECT);
        button.setAnchor(new Rectangle(60, 280, 220, 44));
        button.setFillColor(ACCENT);
        button.setLineColor(ACCENT);
        shapeText(button, "Factsheet öffnen", 16);

        caption(slide, "Eine Folie je Anteilsklasse (repeat) · Logo als SVG (Bild) · Ziel aus festen Werten (inline) · "
                + "Text eingefärbt nach Regel · Link auf der Schaltfläche · Hinweis nur bei abgesicherten Klassen");
        footer(slide);
    }

    // --- nur bei Bedarf -------------------------------------------------------------------

    static void warningSlide(XSLFSlide slide) {
        heading(slide, "Hinweis zum Risiko");
        XSLFAutoShape sign = name(slide.createAutoShape(), "symbol_warnung");
        sign.setShapeType(ShapeType.TRIANGLE);
        sign.setAnchor(new Rectangle(60, 110, 80, 70));
        sign.setFillColor(ORANGE);
        sign.setLineColor(ORANGE);
        shapeText(sign, "!", 28);
        sign.setVerticalAlignment(VerticalAlignment.BOTTOM);
        XSLFTextBox box = text(slide, "txt_warnung", new Rectangle(170, 110, 730, 120),
                "Der maximale Drawdown seit Jahresbeginn liegt bei {drawdown:0.0 %|–} und damit über der Schwelle "
                        + "von 5 %.", 20, DARK, true);
        box.setWordWrap(true);
        paragraph(box, "Das Fondsmanagement beobachtet die Entwicklung und berichtet im nächsten Monatsreport.", 16,
                GREY);
        caption(slide, "Diese Folie bleibt nur, wenn die Abfrage einen Treffer liefert (Folien-Binding, sonst "
                + "entfernt)");
        footer(slide);
    }

    // --- Hilfen -------------------------------------------------------------------------------------

    /** Text der Charts: Achsen, Legende, Beschriftungen (Schiefergrau, Kontrast 7,6:1 auf Weiß). */
    private static final String CHART_TEXT = "475569";

    /** Achsenlinien ohne Gitter: helles Schiefergrau. */
    private static final String AXIS_LINE = "CBD5E1";

    /**
     * Einheitlicher, ruhiger Stil aller Charts der Vorlage: Text 9 pt in {@link #CHART_TEXT} und der Schrift der
     * Folien, keine Teilstriche, Werteachsen mit Gitterlinien ohne eigene Linie, übrige Achsen mit heller Linie.
     */
    static void calmCharts(XMLSlideShow show) {
        for (XSLFChart chart : show.getCharts()) {
            var space = chart.getCTChartSpace();
            try {
                // Wurzelelement beim Laden verwerfen: sonst steckt ein c:txPr im c:txPr, und PowerPoint muss die
                // Datei reparieren (und leert dabei die Folien mit Charts)
                var txPr = org.openxmlformats.schemas.drawingml.x2006.main.CTTextBody.Factory.parse(
                        ("<c:txPr xmlns:c=\"%1$s\" xmlns:a=\"%2$s\"><a:bodyPr/><a:lstStyle/><a:p><a:pPr>"
                                + "<a:defRPr sz=\"900\"><a:solidFill><a:srgbClr val=\"%3$s\"/></a:solidFill>"
                                + "<a:latin typeface=\"%4$s\"/></a:defRPr></a:pPr><a:endParaRPr lang=\"de-DE\"/>"
                                + "</a:p></c:txPr>").formatted(C, A, CHART_TEXT, FONT),
                        new org.apache.xmlbeans.XmlOptions().setLoadReplaceDocumentElement(null));
                space.setTxPr(txPr);
            } catch (org.apache.xmlbeans.XmlException e) {
                throw new IllegalStateException(e);
            }
            var plot = chart.getCTChart().getPlotArea();
            // c:grouping ist in c:lineChart Pflicht, POI legt es nicht an
            for (var group : plot.getLineChartList()) {
                if (group.getGrouping() == null) {
                    group.addNewGrouping().setVal(org.openxmlformats.schemas.drawingml.x2006.chart.STGrouping.STANDARD);
                }
            }
            for (var ax : plot.getCatAxList()) {
                ax.getMajorTickMark().setVal(org.openxmlformats.schemas.drawingml.x2006.chart.STTickMark.NONE);
                axisLine(ax.isSetSpPr() ? ax.getSpPr() : ax.addNewSpPr(), AXIS_LINE);
            }
            for (var ax : plot.getDateAxList()) {
                ax.getMajorTickMark().setVal(org.openxmlformats.schemas.drawingml.x2006.chart.STTickMark.NONE);
                axisLine(ax.isSetSpPr() ? ax.getSpPr() : ax.addNewSpPr(), AXIS_LINE);
            }
            for (var ax : plot.getValAxList()) {
                ax.getMajorTickMark().setVal(org.openxmlformats.schemas.drawingml.x2006.chart.STTickMark.NONE);
                axisLine(ax.isSetSpPr() ? ax.getSpPr() : ax.addNewSpPr(), ax.isSetMajorGridlines() ? null : AXIS_LINE);
            }
        }
    }

    /** Linie einer Achse: Farbe RRGGBB oder {@code null} für keine Linie. */
    private static void axisLine(org.openxmlformats.schemas.drawingml.x2006.main.CTShapeProperties sp, String color) {
        var ln = sp.isSetLn() ? sp.getLn() : sp.addNewLn();
        ln.setW(9525);
        if (ln.isSetSolidFill()) {
            ln.unsetSolidFill();
        }
        if (ln.isSetNoFill()) {
            ln.unsetNoFill();
        }
        if (color == null) {
            ln.addNewNoFill();
        } else {
            ln.addNewSolidFill().addNewSrgbClr().setVal(java.util.HexFormat.of().parseHex(color));
        }
    }

    /**
     * Balken und Säulen wie in PowerPoint angelegte Charts:
     * <ul>
     *   <li>zwischen den Teilstrichen der Kategorienachse. POI legt Werteachsen mit {@code crossBetween=midCat} an:
     *       PowerPoint setzt dann die erste und letzte Kategorie auf die Achsenkante und schneidet deren Balken zur
     *       Hälfte ab (LibreOffice zeigt das nicht).</li>
     *   <li>mit {@code invertIfNegative=0} je Reihe. Fehlt das Element (POI), zeichnet LibreOffice negative Werte
     *       als positive Balken.</li>
     * </ul>
     */
    static void barChartsLikePowerPoint(XMLSlideShow show) {
        for (XSLFChart chart : show.getCharts()) {
            var plot = chart.getCTChart().getPlotArea();
            if (plot.sizeOfBarChartArray() == 0) {
                continue;
            }
            for (var ax : plot.getValAxList()) {
                (ax.isSetCrossBetween() ? ax.getCrossBetween() : ax.addNewCrossBetween())
                        .setVal(org.openxmlformats.schemas.drawingml.x2006.chart.STCrossBetween.BETWEEN);
            }
            for (var group : plot.getBarChartList()) {
                for (var ser : group.getSerList()) {
                    (ser.isSetInvertIfNegative() ? ser.getInvertIfNegative() : ser.addNewInvertIfNegative())
                            .setVal(false);
                }
            }
        }
    }

    private static XSLFChart chart(XMLSlideShow show, XSLFSlide slide, String name, int x, int y, int w, int h) {
        XSLFChart chart = show.createChart();
        slide.addChart(chart, rect(x, y, w, h));
        nameLastGraphicFrame(slide, name);
        return chart;
    }

    /** Linien mit Datumsachse und Monatsstrichen; Kategorien sind echte Datumswerte. */
    static void dateLineChart(XSLFChart chart, LocalDate first, int months, String format, String[] names,
                              Color[] colors, Double[][] values) {
        LocalDate[] dates = new LocalDate[months];
        for (int i = 0; i < months; i++) {
            dates[i] = first.plusMonths(i);
        }
        dateLineChart(chart, dates, format, false, names, colors, values);
    }

    /** Linien mit Datumsachse; Hauptstriche je Monat oder je Jahr. */
    static void dateLineChart(XSLFChart chart, LocalDate[] dates, String format, boolean years, String[] names,
                              Color[] colors, Double[][] values) {
        XDDFDateAxis x = chart.createDateAxis(AxisPosition.BOTTOM);
        XDDFValueAxis y = chart.createValueAxis(AxisPosition.LEFT);
        y.setCrosses(AxisCrosses.AUTO_ZERO);
        y.getOrAddMajorGridProperties().setLineProperties(line(GRID, 0.75));
        Double[] serials = java.util.Arrays.stream(dates).map(org.apache.poi.ss.usermodel.DateUtil::getExcelDate)
                .toArray(Double[]::new);
        XDDFNumericalDataSource<Double> cats = XDDFDataSourcesFactory.fromArray(serials,
                chart.formatRange(new CellRangeAddress(1, serials.length, 0, 0)), 0);
        cats.setFormatCode("dd.mm.yyyy");
        XDDFLineChartData data = (XDDFLineChartData) chart.createData(ChartTypes.LINE, x, y);
        for (int i = 0; i < names.length; i++) {
            series(chart, data, cats, values[i], names[i], i + 1, colors[i], true);
        }
        chart.plot(data);
        var ax = chart.getCTChart().getPlotArea().getDateAxArray(0);
        (ax.isSetBaseTimeUnit() ? ax.getBaseTimeUnit() : ax.addNewBaseTimeUnit()).setVal(STTimeUnit.DAYS);
        (ax.isSetMajorUnit() ? ax.getMajorUnit() : ax.addNewMajorUnit()).setVal(years ? 1 : 2);
        (ax.isSetMajorTimeUnit() ? ax.getMajorTimeUnit() : ax.addNewMajorTimeUnit())
                .setVal(years ? STTimeUnit.YEARS : STTimeUnit.MONTHS);
        var fmt = ax.isSetNumFmt() ? ax.getNumFmt() : ax.addNewNumFmt();
        fmt.setFormatCode(format);
        fmt.setSourceLinked(false);
    }

    private static XDDFDataSource<String> cats(XSLFChart chart, String[] values, int column) {
        return XDDFDataSourcesFactory.fromArray(values,
                chart.formatRange(new CellRangeAddress(1, values.length, column, column)), column);
    }

    private static XDDFNumericalDataSource<Double> nums(XSLFChart chart, Double[] values, int column) {
        return XDDFDataSourcesFactory.fromArray(values,
                chart.formatRange(new CellRangeAddress(1, values.length, column, column)), column);
    }

    private static void series(XSLFChart chart, XDDFChartData data, XDDFDataSource<?> cats, Double[] values,
                               String title, int column, Color color, boolean asLine) {
        XDDFChartData.Series s = data.addSeries(cats, nums(chart, values, column));
        s.setTitle(title, chart.setSheetTitle(title, column));
        XDDFShapeProperties props = new XDDFShapeProperties();
        if (asLine) {
            props.setLineProperties(line(color, 2.25));
        } else {
            props.setFillProperties(solid(color));
        }
        s.setShapeProperties(props);
        if (s instanceof XDDFLineChartData.Series l) {
            l.setSmooth(false);
            l.setMarkerStyle(MarkerStyle.NONE);
        }
    }

    private static XDDFSolidFillProperties solid(Color color) {
        return new XDDFSolidFillProperties(XDDFColor.from(
                new byte[] {(byte) color.getRed(), (byte) color.getGreen(), (byte) color.getBlue()}));
    }

    private static XSSFSheet sheet(XSLFChart chart) {
        try {
            return chart.getWorkbook().getSheetAt(0);
        } catch (IOException | org.apache.poi.openxml4j.exceptions.InvalidFormatException e) {
            throw new IllegalStateException("Arbeitsmappe des Charts nicht lesbar", e);
        }
    }

    /**
     * Stellt die Kategorien aller Reihen auf zwei Ebenen um ({@code multiLvlStrRef} über Spalte A und B), wie
     * PowerPoint es bei zwei Kategorienspalten tut; mit Zwischenspeicher, damit die Vorlage auch ohne Lauf rendert.
     */
    private static void multiLevelCategories(XSLFChart chart, String[] outer, String[] inner) {
        XSSFSheet sheet = sheet(chart);
        sheet.getRow(0).createCell(0).setCellValue("Jahr");
        for (int i = 0; i < outer.length; i++) {
            if (outer[i] != null) {
                sheet.getRow(i + 1).createCell(0).setCellValue(outer[i]);
            }
        }
        String f = sheet.getSheetName() + "!$A$2:$B$" + (inner.length + 1);
        for (var ser : chart.getCTChart().getPlotArea().getBarChartArray(0).getSerArray()) {
            var cat = ser.getCat();
            cat.unsetStrRef();
            CTMultiLvlStrRef ref = cat.addNewMultiLvlStrRef();
            ref.setF(f);
            CTMultiLvlStrData cache = ref.addNewMultiLvlStrCache();
            cache.addNewPtCount().setVal(inner.length);
            var lvl = cache.addNewLvl();
            for (int i = 0; i < inner.length; i++) {
                var pt = lvl.addNewPt();
                pt.setIdx(i);
                pt.setV(inner[i]);
            }
            var top = cache.addNewLvl();
            for (int i = 0; i < outer.length; i++) {
                if (outer[i] != null) {
                    var pt = top.addNewPt();
                    pt.setIdx(i);
                    pt.setV(outer[i]);
                }
            }
        }
        var catAx = chart.getCTChart().getPlotArea().getCatAxArray(0);
        (catAx.isSetNoMultiLvlLbl() ? catAx.getNoMultiLvlLbl() : catAx.addNewNoMultiLvlLbl()).setVal(false);
    }

    /** Ersetzt die erste Diagrammgruppe durch {@code xml} (POI legt Blasen- und Kursdiagramme nicht selbst an). */
    private static void replaceGroup(XSLFChart chart, String xml) {
        CTPlotArea plot = chart.getCTChart().getPlotArea();
        XmlObject group = plot.sizeOfScatterChartArray() > 0 ? plot.getScatterChartArray(0)
                : plot.getLineChartArray(0);
        XmlObject fragment;
        try {
            fragment = XmlObject.Factory.parse(xml);
        } catch (XmlException e) {
            throw new IllegalStateException(e);
        }
        try (XmlCursor target = group.newCursor(); XmlCursor source = fragment.newCursor()) {
            source.toFirstChild();
            source.copyXml(target);
        }
        try (XmlCursor old = group.newCursor()) {
            old.removeXml();
        }
    }

    private static String strRef(String f, String value) {
        return "<c:strRef><c:f>" + f + "</c:f><c:strCache><c:ptCount val=\"1\"/><c:pt idx=\"0\"><c:v>" + value
                + "</c:v></c:pt></c:strCache></c:strRef>";
    }

    private static String strRefList(String f, String[] values) {
        StringBuilder b = new StringBuilder("<c:strRef><c:f>").append(f).append("</c:f><c:strCache><c:ptCount val=\"")
                .append(values.length).append("\"/>");
        for (int i = 0; i < values.length; i++) {
            b.append("<c:pt idx=\"").append(i).append("\"><c:v>").append(values[i]).append("</c:v></c:pt>");
        }
        return b.append("</c:strCache></c:strRef>").toString();
    }

    private static String numRef(String f, double[] values) {
        StringBuilder b = new StringBuilder("<c:numRef><c:f>").append(f).append("</c:f><c:numCache>")
                .append("<c:formatCode>General</c:formatCode><c:ptCount val=\"").append(values.length).append("\"/>");
        for (int i = 0; i < values.length; i++) {
            b.append("<c:pt idx=\"").append(i).append("\"><c:v>").append(String.format(Locale.ROOT, "%s", values[i]))
                    .append("</c:v></c:pt>");
        }
        return b.append("</c:numCache></c:numRef>").toString();
    }

    private static Double[] box(double[] values) {
        return java.util.Arrays.stream(values).boxed().toArray(Double[]::new);
    }


    private static void label(XSLFSlide slide, int x, String value) {
        label(slide, x, 92, value);
    }

    private static void label(XSLFSlide slide, int x, int y, String value) {
        text(slide, "titel_chart", new Rectangle(x, y, 420, 28), value, 14, DARK, true);
    }

    /** Kurze Erklärung am Fuß der Folie, was sie zeigt. */
    private static void caption(XSLFSlide slide, String value) {
        XSLFTextBox box = text(slide, "txt_demo_hinweis", new Rectangle(60, 470, 840, 30), value, 10,
                GREY, false);
        box.setWordWrap(true);
        box.getTextParagraphs().getFirst().getTextRuns().getFirst().setItalic(true);
    }

    private static void paragraph(XSLFTextBox box, String value, double size, Color color) {
        XSLFTextParagraph p = box.addNewTextParagraph();
        p.setSpaceBefore(6.0);
        style(p.addNewTextRun(), size, color, false).setText(value);
    }

    private static void shapeText(XSLFTextShape shape, String value, double size) {
        shape.clearText();
        XSLFTextParagraph p = shape.addNewTextParagraph();
        p.setTextAlign(TextAlign.CENTER);
        style(p.addNewTextRun(), size, Color.WHITE, true).setText(value);
        shape.setVerticalAlignment(VerticalAlignment.MIDDLE);
    }

    private static void row(XSLFTable table, String[] values, double height, Color fill, Color color, boolean bold) {
        row(table, values, height, fill, color, bold, 13);
    }

    private static void row(XSLFTable table, String[] values, double height, Color fill, Color color, boolean bold,
                            double size) {
        row(table, values, height, fill, color, bold, size, values.length >= 5 ? 3 : values.length == 4 ? 2 : 1);
    }

    /** Tabellenzeile; die ersten {@code left} Spalten linksbündig (Text), die übrigen rechtsbündig (Zahlen). */
    private static void row(XSLFTable table, String[] values, double height, Color fill, Color color, boolean bold,
                            double size, int left) {
        XSLFTableRow row = table.addRow();
        row.setHeight(height);
        for (int c = 0; c < values.length; c++) {
            XSLFTableCell cell = row.addCell();
            cell.setFillColor(fill);
            style(cell.setText(values[c]), size, color, bold);
            cell.getTextParagraphs().getFirst().setTextAlign(c < left ? TextAlign.LEFT : TextAlign.RIGHT);
            cell.setVerticalAlignment(VerticalAlignment.MIDDLE);
            cell.setBorderColor(BorderEdge.bottom, Color.WHITE);
            cell.setBorderWidth(BorderEdge.bottom, 1.5);
        }
    }

    private static void notes(XMLSlideShow show, XSLFSlide slide, String value) {
        var notes = show.getNotesSlide(slide);
        for (var shape : notes.getPlaceholders()) {
            if (shape.getTextType() == Placeholder.BODY) {
                shape.setText(value);
                return;
            }
        }
        throw new IllegalStateException("Notizenseite ohne Textplatzhalter");
    }

    private static byte[] placeholderLogo() {
        BufferedImage image = new BufferedImage(240, 80, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(LIGHT);
        g.fillRect(0, 0, 240, 80);
        g.setColor(GREY);
        g.drawRect(0, 0, 239, 79);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 22));
        g.drawString("Logo", 94, 48);
        g.dispose();
        try (var out = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
