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
 * Creates the example template {@code examples/MonthlyReport_Template.pptx} matching
 * {@code examples/monthly-report.json}. Run with {@code ./gradlew exampleTemplate}.
 *
 * <p>The values in tables and charts are placeholder data; the run replaces them. The showcase slides (all chart
 * types, table kinds, slide and image bindings) are created by {@link ExampleShowcase}.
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
        Path target = Path.of(args.length > 0 ? args[0] : "examples/MonthlyReport_Template.pptx");
        Files.createDirectories(target.toAbsolutePath().getParent());
        try (XMLSlideShow show = create(); OutputStream out = Files.newOutputStream(target)) {
            show.write(out);
        }
        System.out.println("Example template written: " + target.toAbsolutePath());
        // The appended slide (append in monthly-report.json) lives next to the template
        Path disclaimer = target.toAbsolutePath().getParent().resolve(ExampleShowcase.DISCLAIMER);
        try (XMLSlideShow show = ExampleShowcase.disclaimer(); OutputStream out = Files.newOutputStream(disclaimer)) {
            show.write(out);
        }
        System.out.println("Appendix written: " + disclaimer);
    }

    public static XMLSlideShow create() {
        XMLSlideShow show = new XMLSlideShow();
        show.setPageSize(new Dimension(960, 540));

        // Structured like a monthly report: overview, performance, positioning, risk, share classes, appendix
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
        XSLFTextBox title = text(slide, "txt_fund_name", new Rectangle(60, 180, 840, 70),
                "{fund_name} ({currency})", 40, Color.WHITE, true);
        title.setWordWrap(true);
        text(slide, "txt_as_of_date", new Rectangle(60, 260, 840, 40),
                "Monthly report as of {asOfDate:MMMM d, yyyy}", 22, new Color(0xCF, 0xE3, 0xEE), false);
        text(slide, "txt_note", new Rectangle(60, 470, 840, 30),
                "For internal use only", 11, new Color(0xCF, 0xE3, 0xEE), false);
    }

    private static void kpiSlide(XSLFSlide slide) {
        heading(slide, "Key figures");
        kpiTable(slide);
        text(slide, "txt_comment", new Rectangle(60, 380, 840, 80),
                "Fund management commentary (maintained by hand and never overwritten).",
                14, GREY, false).setWordWrap(true);
        footer(slide);
    }

    /** Slide 3: daily performance over the last twelve months (date axis) and period table. */
    private static void performanceSlide(XMLSlideShow show, XSLFSlide slide) {
        heading(slide, "Performance over the last twelve months");
        XSLFChart chart = show.createChart();
        slide.addChart(chart, rect(60, 85, 840, 280));
        nameLastGraphicFrame(slide, "chart_performance");
        ExampleShowcase.dateLineChart(chart, java.time.LocalDate.of(2026, 5, 29), 6, "dd.mm.yy",
                new String[] {"Fund", "Benchmark"}, new Color[] {ACCENT, GREY},
                new Double[][] {{100.0, 101.2, 100.6, 102.4, 103.1, 104.0}, {100.0, 100.8, 100.9, 101.7, 102.0,
                        102.9}});
        chart.getOrAddLegend().setPosition(LegendPosition.BOTTOM);

        XSLFTable table = name(slide.createTable(), "tbl_period_returns");
        table.setAnchor(new Rectangle(60, 378, 840, 0));
        String[] header = {"Name", "Period from", "Period to", "Performance", "Volatility p.a."};
        XSLFTableRow head = table.addRow();
        head.setHeight(26);
        for (int c = 0; c < header.length; c++) {
            XSLFTableCell cell = head.addCell();
            cell.setFillColor(DARK);
            style(cell.setText(header[c]), 12, Color.WHITE, true);
            align(cell, c);
        }
        for (String label : new String[] {"Share class", "Benchmark"}) {
            XSLFTableRow row = table.addRow();
            row.setHeight(24);
            for (int c = 0; c < header.length; c++) {
                XSLFTableCell cell = row.addCell();
                cell.setFillColor(LIGHT);
                style(cell.setText(c == 0 ? label : c < 3 ? "01/01/2026" : "0.00 %"), 12, DARK, false);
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

    /** Risk classes as a pie and stress scenarios from the Excel source {@code risk}. */
    private static void riskSlide(XMLSlideShow show, XSLFSlide slide) {
        heading(slide, "Risk classes and stress scenarios");
        XSLFChart chart = show.createChart();
        slide.addChart(chart, rect(40, 95, 420, 370));
        nameLastGraphicFrame(slide, "chart_risk");

        String[] classes = {"Low", "Medium", "High"};
        Double[] shares = {0.45, 0.40, 0.15};
        XDDFDataSource<String> cats = XDDFDataSourcesFactory.fromArray(classes,
                chart.formatRange(new CellRangeAddress(1, classes.length, 0, 0)), 0);
        XDDFNumericalDataSource<Double> values = XDDFDataSourcesFactory.fromArray(shares,
                chart.formatRange(new CellRangeAddress(1, classes.length, 1, 1)), 1);

        XDDFPieChartData data = (XDDFPieChartData) chart.createData(ChartTypes.PIE, null, null);
        data.setVaryColors(true);
        XDDFChartData.Series series = data.addSeries(cats, values);
        series.setTitle("Share", chart.setSheetTitle("Share", 1));
        chart.plot(data);
        chart.getOrAddLegend().setPosition(LegendPosition.BOTTOM);

        text(slide, "title_stress", new Rectangle(490, 92, 410, 28), "Stress scenarios (result for the fund)", 14,
                DARK, true);
        XSLFTable table = name(slide.createTable(), "tbl_stress");
        table.setAnchor(new Rectangle(490, 125, 410, 0));
        String[] header = {"Scenario", "Period", "Result"};
        XSLFTableRow head = table.addRow();
        head.setHeight(24);
        for (int c = 0; c < header.length; c++) {
            XSLFTableCell cell = head.addCell();
            cell.setFillColor(DARK);
            style(cell.setText(header[c]), 11, Color.WHITE, true);
            align(cell, c);
        }
        for (int r = 1; r <= 8; r++) {
            stressRow(table.addRow(), new String[] {"Scenario " + r, "Period", "0.0 %"});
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

    /** The ten largest positions as a bulleted list with links, traffic light and progress bar (shape bindings). */
    private static void positionsSlide(XSLFSlide slide) {
        heading(slide, "Largest positions and status");
        XSLFTextBox list = text(slide, "txt_positions", new Rectangle(60, 95, 520, 380),
                "The ten largest positions as of {asOfDate}", 16, DARK, true);
        list.setWordWrap(true);
        var item = list.addNewTextParagraph();
        item.setBulletCharacter("•");
        item.setIndent(-14.0);
        item.setLeftMargin(18.0);
        item.setSpaceBefore(4.0);
        style(item.addNewTextRun(), 14, DARK, false).setText("{position}: {weight:0.0 %}");

        text(slide, "title_status", new Rectangle(620, 100, 280, 30), "Status", 18, DARK, true);
        var light = name(slide.createAutoShape(), "light_status");
        light.setShapeType(org.apache.poi.sl.usermodel.ShapeType.ELLIPSE);
        light.setAnchor(new Rectangle(620, 140, 40, 40));
        light.setFillColor(GREY);
        light.setLineColor(Color.WHITE);
        text(slide, "txt_status", new Rectangle(670, 145, 230, 30), "Traffic light from data", 14, GREY, false);

        text(slide, "title_ratio", new Rectangle(620, 210, 280, 30), "Investment ratio", 18, DARK, true);
        var track = name(slide.createAutoShape(), "bar_background");
        track.setShapeType(org.apache.poi.sl.usermodel.ShapeType.RECT);
        track.setAnchor(new Rectangle(620, 250, 280, 22));
        track.setFillColor(LIGHT);
        track.setLineColor(LIGHT);
        var bar = name(slide.createAutoShape(), "bar_ratio");
        bar.setShapeType(org.apache.poi.sl.usermodel.ShapeType.RECT);
        bar.setAnchor(new Rectangle(620, 250, 280, 22));
        bar.setFillColor(ACCENT);
        bar.setLineColor(ACCENT);
        text(slide, "txt_ratio", new Rectangle(620, 278, 280, 30), "{invested:0.0 %} invested", 14, GREY, false);
        footer(slide);
    }

    private static void kpiTable(XSLFSlide slide) {
        XSLFTable table = name(slide.createTable(), "tbl_key_figures");
        table.setAnchor(new Rectangle(60, 100, 840, 0));
        String[] header = {"Key figure", "Month", "Year to date"};
        String[][] rows = {{"Performance", "0.00 %", "0.00 %"}, {"Volatility", "0.00 %", "0.00 %"}};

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
        // Frame height = sum of the row heights
        com.pptupdater.core.pptx.TableXml.updateFrameHeight(table);
    }

    static void align(XSLFTableCell cell, int column) {
        cell.getTextParagraphs().getFirst().setTextAlign(column == 0
                ? org.apache.poi.sl.usermodel.TextParagraph.TextAlign.LEFT
                : org.apache.poi.sl.usermodel.TextParagraph.TextAlign.RIGHT);
        cell.setVerticalAlignment(org.apache.poi.sl.usermodel.VerticalAlignment.MIDDLE);
    }

    static void heading(XSLFSlide slide, String title) {
        text(slide, "title", new Rectangle(60, 30, 840, 50), title, 28, DARK, true);
    }

    static void footer(XSLFSlide slide) {
        // Same name on every slide: the txt_footer binding fills all occurrences
        text(slide, "txt_footer", new Rectangle(60, 500, 840, 24),
                "{fund_name} · As of {asOfDate}", 10, GREY, false);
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

    /** Slide background directly in the XML (p:bg); POI's setFillColor does not write it. */
    static void background(XSLFSlide slide, Color color) {
        var cSld = slide.getXmlObject().getCSld();
        var bgPr = (cSld.isSetBg() ? cSld.getBg() : cSld.addNewBg()).addNewBgPr();
        bgPr.addNewSolidFill().addNewSrgbClr().setVal(
                new byte[] {(byte) color.getRed(), (byte) color.getGreen(), (byte) color.getBlue()});
        bgPr.addNewEffectLst();
    }

    /** addChart creates the frame only in the XML; POI's shape list does not know it yet. */
    static void nameLastGraphicFrame(XSLFSlide slide, String shapeName) {
        var tree = slide.getXmlObject().getCSld().getSpTree();
        int count = tree.sizeOfGraphicFrameArray();
        if (count == 0) {
            throw new IllegalStateException("No chart frame found");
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
        // addChart expects EMU
        return new java.awt.geom.Rectangle2D.Double(org.apache.poi.util.Units.toEMU(x),
                org.apache.poi.util.Units.toEMU(y), org.apache.poi.util.Units.toEMU(w),
                org.apache.poi.util.Units.toEMU(h));
    }

}
