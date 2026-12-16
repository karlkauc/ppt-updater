package com.pptupdater.core.testsupport;

import static com.pptupdater.core.testsupport.TestDecks.name;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Rectangle;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xddf.usermodel.XDDFColor;
import org.apache.poi.xddf.usermodel.XDDFLineProperties;
import org.apache.poi.xddf.usermodel.XDDFSolidFillProperties;
import org.apache.poi.xddf.usermodel.chart.ChartTypes;
import org.apache.poi.xddf.usermodel.chart.LegendPosition;
import org.apache.poi.xddf.usermodel.chart.XDDFChartData;
import org.apache.poi.xddf.usermodel.chart.XDDFDataSource;
import org.apache.poi.xddf.usermodel.chart.XDDFDataSourcesFactory;
import org.apache.poi.xddf.usermodel.chart.XDDFNumericalDataSource;
import org.apache.poi.xddf.usermodel.chart.XDDFPieChartData;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFChart;
import org.apache.poi.xslf.usermodel.XSLFSlide;
import org.apache.poi.xslf.usermodel.XSLFTable;
import org.apache.poi.xslf.usermodel.XSLFTableCell;
import org.apache.poi.xslf.usermodel.XSLFTableRow;
import org.apache.poi.xslf.usermodel.XSLFTextBox;
import org.apache.poi.xslf.usermodel.XSLFTextRun;

/**
 * Erzeugt die Beispielvorlage {@code examples/Monatsreport_Template.pptx} passend zu
 * {@code examples/monatsreport.json}. Aufruf: {@code ./gradlew exampleTemplate}.
 *
 * <p>Die Werte in Tabellen und Charts sind Platzhalterdaten; der Lauf ersetzt sie. Die Folien 6 bis 14 (alle
 * Chart-Typen, Tabellenarten, Folien- und Bild-Bindings) legt {@link ExampleShowcase} an.
 */
public final class ExampleTemplate {

    static final Color DARK = new Color(0x1F, 0x3A, 0x5F);
    static final Color ACCENT = new Color(0x2E, 0x86, 0xAB);
    static final Color GREY = new Color(0x6B, 0x72, 0x80);
    static final Color LIGHT = new Color(0xEE, 0xF2, 0xF6);
    static final String FONT = "Calibri";

    private ExampleTemplate() {
    }

    public static void main(String[] args) throws IOException {
        Path target = Path.of(args.length > 0 ? args[0] : "examples/Monatsreport_Template.pptx");
        Files.createDirectories(target.toAbsolutePath().getParent());
        try (XMLSlideShow show = create(); OutputStream out = Files.newOutputStream(target)) {
            show.write(out);
        }
        System.out.println("Beispielvorlage geschrieben: " + target.toAbsolutePath());
        // Angehängte Folie (append in monatsreport.json) liegt neben der Vorlage
        Path disclaimer = target.toAbsolutePath().getParent().resolve(ExampleShowcase.DISCLAIMER);
        try (XMLSlideShow show = ExampleShowcase.disclaimer(); OutputStream out = Files.newOutputStream(disclaimer)) {
            show.write(out);
        }
        System.out.println("Anhang geschrieben: " + disclaimer);
    }

    public static XMLSlideShow create() {
        XMLSlideShow show = new XMLSlideShow();
        show.setPageSize(new Dimension(960, 540));

        // Aufbau wie ein Monatsreport: Überblick, Performance, Positionierung, Risiko, Anteilsklassen, Anhang
        titleSlide(show.createSlide());
        kpiSlide(show.createSlide());
        performanceSlide(show, show.createSlide());
        ExampleShowcase.performanceOverviewSlide(show, show.createSlide());
        ExampleShowcase.contributionSlide(show, show.createSlide());
        ExampleShowcase.comparisonSlide(show, show.createSlide());
        ExampleShowcase.monthlySlide(show, show.createSlide());
        ExampleShowcase.priceSlide(show, show.createSlide());
        ExampleShowcase.allocationSlide(show, show.createSlide());
        ExampleShowcase.assetHistorySlide(show, show.createSlide());
        ExampleShowcase.bondSlide(show, show.createSlide());
        positionsSlide(show.createSlide());
        ExampleShowcase.positionsSlide(show.createSlide());
        riskSlide(show, show.createSlide());
        ExampleShowcase.riskProfileSlide(show, show.createSlide());
        ExampleShowcase.warningSlide(show.createSlide());
        ExampleShowcase.yearlyReturnsSlide(show.createSlide());
        ExampleShowcase.shareClassSlide(show, show.createSlide());
        ExampleShowcase.transactionsSlide(show.createSlide());
        ExampleShowcase.barChartsLikePowerPoint(show);
        ExampleShowcase.calmCharts(show);
        return show;
    }

    private static void titleSlide(XSLFSlide slide) {
        background(slide, DARK);
        XSLFTextBox title = text(slide, "txt_fondsname", new Rectangle(60, 180, 840, 70),
                "{fund_name} ({currency})", 40, Color.WHITE, true);
        title.setWordWrap(true);
        text(slide, "txt_stichtag", new Rectangle(60, 260, 840, 40),
                "Monatsreport per {stichtag:d. MMMM yyyy}", 22, new Color(0xCF, 0xE3, 0xEE), false);
        text(slide, "txt_hinweis", new Rectangle(60, 470, 840, 30),
                "Nur für den internen Gebrauch", 11, new Color(0xCF, 0xE3, 0xEE), false);
    }

    private static void kpiSlide(XSLFSlide slide) {
        heading(slide, "Kennzahlen");
        kpiTable(slide);
        text(slide, "txt_kommentar", new Rectangle(60, 380, 840, 80),
                "Kommentar des Fondsmanagements (wird manuell gepflegt und nie überschrieben).",
                14, GREY, false).setWordWrap(true);
        footer(slide);
    }

    /** Folie 3: tägliche Wertentwicklung der letzten zwölf Monate (Datumsachse) und Zeitraum-Tabelle. */
    private static void performanceSlide(XMLSlideShow show, XSLFSlide slide) {
        heading(slide, "Wertentwicklung der letzten zwölf Monate");
        XSLFChart chart = show.createChart();
        slide.addChart(chart, rect(60, 85, 840, 280));
        nameLastGraphicFrame(slide, "chart_performance");
        ExampleShowcase.dateLineChart(chart, java.time.LocalDate.of(2026, 5, 29), 6, "dd.mm.yy",
                new String[] {"Fonds", "Benchmark"}, new Color[] {ACCENT, GREY},
                new Double[][] {{100.0, 101.2, 100.6, 102.4, 103.1, 104.0}, {100.0, 100.8, 100.9, 101.7, 102.0,
                        102.9}});
        chart.getOrAddLegend().setPosition(LegendPosition.BOTTOM);

        XSLFTable table = name(slide.createTable(), "tbl_wertentwicklung");
        table.setAnchor(new Rectangle(60, 378, 840, 0));
        String[] header = {"Bezeichnung", "Zeitraum von", "Zeitraum bis", "Performance", "Volatilität p. a."};
        XSLFTableRow head = table.addRow();
        head.setHeight(26);
        for (int c = 0; c < header.length; c++) {
            XSLFTableCell cell = head.addCell();
            cell.setFillColor(DARK);
            style(cell.setText(header[c]), 12, Color.WHITE, true);
            align(cell, c);
        }
        for (String label : new String[] {"Anteilsklasse", "Benchmark"}) {
            XSLFTableRow row = table.addRow();
            row.setHeight(24);
            for (int c = 0; c < header.length; c++) {
                XSLFTableCell cell = row.addCell();
                cell.setFillColor(LIGHT);
                style(cell.setText(c == 0 ? label : c < 3 ? "01.01.2026" : "0,00 %"), 12, DARK, false);
                align(cell, c);
                cell.setBorderColor(org.apache.poi.sl.usermodel.TableCell.BorderEdge.bottom, Color.WHITE);
                cell.setBorderWidth(org.apache.poi.sl.usermodel.TableCell.BorderEdge.bottom, 1.5);
            }
        }
        table.setColumnWidth(0, 280);
        for (int c = 1; c < header.length; c++) {
            table.setColumnWidth(c, 140);
        }
        com.pptupdater.core.pptx.TableXml.updateFrameHeight(table);
        footer(slide);
    }

    /** Risikoklassen als Torte und Stress-Szenarien aus der Excel-Quelle {@code risiko}. */
    private static void riskSlide(XMLSlideShow show, XSLFSlide slide) {
        heading(slide, "Risikoklassen und Stress-Szenarien");
        XSLFChart chart = show.createChart();
        slide.addChart(chart, rect(40, 95, 420, 370));
        nameLastGraphicFrame(slide, "chart_risiko");

        String[] classes = {"Niedrig", "Mittel", "Hoch"};
        Double[] shares = {0.45, 0.40, 0.15};
        XDDFDataSource<String> cats = XDDFDataSourcesFactory.fromArray(classes,
                chart.formatRange(new CellRangeAddress(1, classes.length, 0, 0)), 0);
        XDDFNumericalDataSource<Double> values = XDDFDataSourcesFactory.fromArray(shares,
                chart.formatRange(new CellRangeAddress(1, classes.length, 1, 1)), 1);

        XDDFPieChartData data = (XDDFPieChartData) chart.createData(ChartTypes.PIE, null, null);
        data.setVaryColors(true);
        XDDFChartData.Series series = data.addSeries(cats, values);
        series.setTitle("Anteil", chart.setSheetTitle("Anteil", 1));
        chart.plot(data);
        chart.getOrAddLegend().setPosition(LegendPosition.BOTTOM);

        text(slide, "titel_stress", new Rectangle(490, 92, 410, 28), "Stress-Szenarien (Ergebnis für den Fonds)", 14,
                DARK, true);
        XSLFTable table = name(slide.createTable(), "tbl_stress");
        table.setAnchor(new Rectangle(490, 125, 410, 0));
        String[] header = {"Szenario", "Zeitraum", "Ergebnis"};
        XSLFTableRow head = table.addRow();
        head.setHeight(24);
        for (int c = 0; c < header.length; c++) {
            XSLFTableCell cell = head.addCell();
            cell.setFillColor(DARK);
            style(cell.setText(header[c]), 11, Color.WHITE, true);
            align(cell, c);
        }
        for (int r = 1; r <= 8; r++) {
            stressRow(table.addRow(), new String[] {"Szenario " + r, "Zeitraum", "0,0 %"});
        }
        table.setColumnWidth(0, 190);
        table.setColumnWidth(1, 150);
        table.setColumnWidth(2, 70);
        com.pptupdater.core.pptx.TableXml.updateFrameHeight(table);
        footer(slide);
    }

    private static void stressRow(XSLFTableRow row, String[] sample) {
        row.setHeight(22);
        for (int c = 0; c < sample.length; c++) {
            XSLFTableCell cell = row.addCell();
            cell.setFillColor(LIGHT);
            style(cell.setText(sample[c]), 11, DARK, false);
            cell.getTextParagraphs().getFirst().setTextAlign(c == 2
                    ? org.apache.poi.sl.usermodel.TextParagraph.TextAlign.RIGHT
                    : org.apache.poi.sl.usermodel.TextParagraph.TextAlign.LEFT);
            cell.setVerticalAlignment(org.apache.poi.sl.usermodel.VerticalAlignment.MIDDLE);
            cell.setBorderColor(org.apache.poi.sl.usermodel.TableCell.BorderEdge.bottom, Color.WHITE);
            cell.setBorderWidth(org.apache.poi.sl.usermodel.TableCell.BorderEdge.bottom, 1.5);
        }
    }

    /** Die zehn größten Positionen als Aufzählung mit Links, Ampel und Fortschrittsbalken (Form-Bindings). */
    private static void positionsSlide(XSLFSlide slide) {
        heading(slide, "Größte Positionen und Status");
        XSLFTextBox list = text(slide, "txt_positionen", new Rectangle(60, 95, 520, 380),
                "Die zehn größten Positionen per {stichtag}", 16, DARK, true);
        list.setWordWrap(true);
        var item = list.addNewTextParagraph();
        item.setBulletCharacter("•");
        item.setIndent(-14.0);
        item.setLeftMargin(18.0);
        item.setSpaceBefore(4.0);
        style(item.addNewTextRun(), 14, DARK, false).setText("{position}: {weight:0.0 %}");

        text(slide, "titel_status", new Rectangle(620, 100, 280, 30), "Status", 18, DARK, true);
        var light = name(slide.createAutoShape(), "ampel_status");
        light.setShapeType(org.apache.poi.sl.usermodel.ShapeType.ELLIPSE);
        light.setAnchor(new Rectangle(620, 140, 40, 40));
        light.setFillColor(GREY);
        light.setLineColor(Color.WHITE);
        text(slide, "txt_status", new Rectangle(670, 145, 230, 30), "Ampel nach Daten", 14, GREY, false);

        text(slide, "titel_quote", new Rectangle(620, 210, 280, 30), "Investitionsgrad", 18, DARK, true);
        var track = name(slide.createAutoShape(), "balken_hintergrund");
        track.setShapeType(org.apache.poi.sl.usermodel.ShapeType.RECT);
        track.setAnchor(new Rectangle(620, 250, 280, 22));
        track.setFillColor(LIGHT);
        track.setLineColor(LIGHT);
        var bar = name(slide.createAutoShape(), "balken_quote");
        bar.setShapeType(org.apache.poi.sl.usermodel.ShapeType.RECT);
        bar.setAnchor(new Rectangle(620, 250, 280, 22));
        bar.setFillColor(ACCENT);
        bar.setLineColor(ACCENT);
        text(slide, "txt_quote", new Rectangle(620, 278, 280, 30), "{invested:0.0 %} investiert", 14, GREY, false);
        footer(slide);
    }

    private static void kpiTable(XSLFSlide slide) {
        XSLFTable table = name(slide.createTable(), "tbl_kennzahlen");
        table.setAnchor(new Rectangle(60, 100, 840, 0));
        String[] header = {"Kennzahl", "Monat", "seit Jahresbeginn"};
        String[][] rows = {{"Wertentwicklung", "0,00 %", "0,00 %"}, {"Volatilität", "0,00 %", "0,00 %"}};

        XSLFTableRow headerRow = table.addRow();
        headerRow.setHeight(30);
        for (int c = 0; c < header.length; c++) {
            XSLFTableCell cell = headerRow.addCell();
            cell.setFillColor(DARK);
            style(cell.setText(header[c]), 14, Color.WHITE, true);
            align(cell, c);
        }
        for (String[] values : rows) {
            XSLFTableRow row = table.addRow();
            row.setHeight(28);
            for (int c = 0; c < values.length; c++) {
                XSLFTableCell cell = row.addCell();
                cell.setFillColor(LIGHT);
                style(cell.setText(values[c]), 14, DARK, false);
                align(cell, c);
                cell.setBorderColor(org.apache.poi.sl.usermodel.TableCell.BorderEdge.bottom, Color.WHITE);
                cell.setBorderWidth(org.apache.poi.sl.usermodel.TableCell.BorderEdge.bottom, 1.5);
            }
        }
        table.setColumnWidth(0, 440);
        table.setColumnWidth(1, 200);
        table.setColumnWidth(2, 200);
        // Rahmenhöhe = Summe der Zeilenhöhen
        com.pptupdater.core.pptx.TableXml.updateFrameHeight(table);
    }

    static void align(XSLFTableCell cell, int column) {
        cell.getTextParagraphs().getFirst().setTextAlign(column == 0
                ? org.apache.poi.sl.usermodel.TextParagraph.TextAlign.LEFT
                : org.apache.poi.sl.usermodel.TextParagraph.TextAlign.RIGHT);
        cell.setVerticalAlignment(org.apache.poi.sl.usermodel.VerticalAlignment.MIDDLE);
    }

    static void heading(XSLFSlide slide, String title) {
        text(slide, "titel", new Rectangle(60, 30, 840, 50), title, 28, DARK, true);
    }

    static void footer(XSLFSlide slide) {
        // Gleicher Name auf jeder Folie: das Binding txt_fusszeile befüllt alle Vorkommen
        text(slide, "txt_fusszeile", new Rectangle(60, 500, 840, 24),
                "{fund_name} · Stand {stichtag}", 10, GREY, false);
    }

    static XSLFTextBox text(XSLFSlide slide, String shapeName, Rectangle anchor, String value,
                                    double size, Color color, boolean bold) {
        XSLFTextBox box = name(slide.createTextBox(), shapeName);
        box.setAnchor(anchor);
        box.clearText();
        style(box.addNewTextParagraph().addNewTextRun(), size, color, bold).setText(value);
        return box;
    }

    static XSLFTextRun style(XSLFTextRun run, double size, Color color, boolean bold) {
        run.setFontFamily(FONT);
        run.setFontSize(size);
        run.setFontColor(color);
        run.setBold(bold);
        return run;
    }

    /** Folienhintergrund direkt im XML (p:bg); POIs setFillColor schreibt ihn nicht. */
    static void background(XSLFSlide slide, Color color) {
        var cSld = slide.getXmlObject().getCSld();
        var bgPr = (cSld.isSetBg() ? cSld.getBg() : cSld.addNewBg()).addNewBgPr();
        bgPr.addNewSolidFill().addNewSrgbClr().setVal(
                new byte[] {(byte) color.getRed(), (byte) color.getGreen(), (byte) color.getBlue()});
        bgPr.addNewEffectLst();
    }

    /** addChart legt den Rahmen nur im XML an; POIs Shape-Liste kennt ihn noch nicht. */
    static void nameLastGraphicFrame(XSLFSlide slide, String shapeName) {
        var tree = slide.getXmlObject().getCSld().getSpTree();
        int count = tree.sizeOfGraphicFrameArray();
        if (count == 0) {
            throw new IllegalStateException("Kein Chart-Rahmen gefunden");
        }
        tree.getGraphicFrameArray(count - 1).getNvGraphicFramePr().getCNvPr().setName(shapeName);
    }

    static XDDFLineProperties line(Color color, double width) {
        XDDFLineProperties line = new XDDFLineProperties();
        line.setFillProperties(new XDDFSolidFillProperties(XDDFColor.from(
                new byte[] {(byte) color.getRed(), (byte) color.getGreen(), (byte) color.getBlue()})));
        line.setWidth(width);
        return line;
    }

    static java.awt.geom.Rectangle2D rect(int x, int y, int w, int h) {
        // addChart erwartet EMU
        return new java.awt.geom.Rectangle2D.Double(org.apache.poi.util.Units.toEMU(x),
                org.apache.poi.util.Units.toEMU(y), org.apache.poi.util.Units.toEMU(w),
                org.apache.poi.util.Units.toEMU(h));
    }

}
