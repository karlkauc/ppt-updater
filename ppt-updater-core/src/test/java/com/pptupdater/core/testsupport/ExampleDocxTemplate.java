package com.pptupdater.core.testsupport;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.apache.poi.common.usermodel.PictureType;
import org.apache.poi.openxml4j.exceptions.InvalidFormatException;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.util.Units;
import org.apache.poi.xddf.usermodel.XDDFColor;
import org.apache.poi.xddf.usermodel.XDDFLineProperties;
import org.apache.poi.xddf.usermodel.XDDFSolidFillProperties;
import org.apache.poi.xddf.usermodel.chart.AxisCrosses;
import org.apache.poi.xddf.usermodel.chart.AxisPosition;
import org.apache.poi.xddf.usermodel.chart.BarDirection;
import org.apache.poi.xddf.usermodel.chart.BarGrouping;
import org.apache.poi.xddf.usermodel.chart.ChartTypes;
import org.apache.poi.xddf.usermodel.chart.LegendPosition;
import org.apache.poi.xddf.usermodel.chart.MarkerStyle;
import org.apache.poi.xddf.usermodel.chart.XDDFBarChartData;
import org.apache.poi.xddf.usermodel.chart.XDDFDataSourcesFactory;
import org.apache.poi.xddf.usermodel.chart.XDDFLineChartData;
import org.apache.poi.xwpf.model.XWPFHeaderFooterPolicy;
import org.apache.poi.xwpf.usermodel.ParagraphAlignment;
import org.apache.poi.xwpf.usermodel.XWPFChart;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTBookmark;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTSdtBlock;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STShd;

/**
 * Erzeugt {@code examples/Factsheet_Template.docx}, die Word-Vorlage der Demo ({@code factsheet.json}). Sie zeigt alle
 * Ziele eines Word-Dokuments: Platzhalter im ganzen Dokument (auch in der Fußzeile), ein Inhaltssteuerelement
 * {@code ctl_kommentar}, eine Textmarke {@code bm_waehrung}, die Tabellen {@code tbl_kennzahlen} und
 * {@code tbl_positionen} (Alternativtext-Titel, mit Summenzeile), die Charts {@code chart_performance} und
 * {@code chart_risiko} und das Bild {@code img_logo}.
 */
public final class ExampleDocxTemplate {

    private static final String ACCENT = "1F3A5F";
    private static final String LIGHT = "E8EEF4";

    private ExampleDocxTemplate() {
    }

    public static void main(String[] args) throws Exception {
        Path target = Path.of(args.length > 0 ? args[0] : "examples/Factsheet_Template.docx");
        try (XWPFDocument document = create(); OutputStream out = Files.newOutputStream(target)) {
            document.write(out);
        }
        System.out.println("Word-Vorlage geschrieben: " + target.toAbsolutePath());
    }

    public static XWPFDocument create() throws IOException, InvalidFormatException {
        XWPFDocument doc = new XWPFDocument();

        XWPFParagraph head = doc.createParagraph();
        XWPFRun logo = head.createRun();
        logo.addPicture(new ByteArrayInputStream(logo()), PictureType.PNG, "logo.png", Units.toEMU(120),
                Units.toEMU(40));
        logo.getCTR().getDrawingArray(0).getInlineArray(0).getDocPr().setName("img_logo");
        head.setAlignment(ParagraphAlignment.RIGHT);

        XWPFParagraph title = doc.createParagraph();
        text(title, "Factsheet {fund_name}", 20, true, ACCENT);
        XWPFParagraph sub = doc.createParagraph();
        text(sub, "Fonds {fundId} · Stand {stichtag:dd. MMMM yyyy} · Fondswährung ", 10, false, null);
        bookmark(sub, "bm_waehrung", "EUR", 1);

        // Inhaltssteuerelement mit Platzhalter
        CTSdtBlock sdt = doc.getDocument().getBody().addNewSdt();
        sdt.addNewSdtPr().addNewTag().setVal("ctl_kommentar");
        sdt.getSdtPr().addNewAlias().setVal("Kommentar");
        var p = sdt.addNewSdtContent().addNewP();
        var r = p.addNewR();
        r.addNewRPr().addNewI();
        r.addNewT().setStringValue("Wertentwicklung im Berichtsmonat: {value_month:0.00 %}, seit Jahresbeginn:"
                + " {value_ytd:0.00 %}.");

        heading(doc, "Kennzahlen");
        XWPFTable kpis = table(doc, "tbl_kennzahlen", new String[] {"Kennzahl", "Monat", "seit Jahresbeginn"},
                new int[] {4200, 2200, 2600}, false);
        kpis.getCTTbl().getTblPr().addNewTblDescription().setVal("Kennzahlen des Fonds");

        heading(doc, "Wertentwicklung (indexiert)");
        lineChart(doc);
        heading(doc, "Risikoklassen");
        barChart(doc);

        heading(doc, "Positionen");
        table(doc, "tbl_positionen", new String[] {"Anlageklasse", "Position", "Gewicht"},
                new int[] {2600, 4800, 1600}, true);

        var policy = new XWPFHeaderFooterPolicy(doc);
        var footer = policy.createFooter(XWPFHeaderFooterPolicy.DEFAULT);
        XWPFParagraph fp = footer.getParagraphArray(0) != null ? footer.getParagraphArray(0)
                : footer.createParagraph();
        fp.setAlignment(ParagraphAlignment.CENTER);
        text(fp, "{fund_name} · Factsheet per {stichtag}", 8, false, "6B7280");
        return doc;
    }

    private static void heading(XWPFDocument doc, String text) {
        XWPFParagraph p = doc.createParagraph();
        p.setSpacingBefore(240);
        p.setKeepNext(true);
        text(p, text, 13, true, ACCENT);
    }

    private static XWPFRun text(XWPFParagraph p, String text, int size, boolean bold, String color) {
        XWPFRun run = p.createRun();
        run.setText(text);
        run.setFontSize(size);
        run.setBold(bold);
        if (color != null) {
            run.setColor(color);
        }
        return run;
    }

    private static void bookmark(XWPFParagraph p, String name, String value, int id) {
        CTBookmark start = p.getCTP().addNewBookmarkStart();
        start.setName(name);
        start.setId(BigInteger.valueOf(id));
        text(p, value, 10, true, null);
        p.getCTP().addNewBookmarkEnd().setId(BigInteger.valueOf(id));
    }

    /** Tabelle mit Kopfzeile, einer Musterzeile und optional einer Summenzeile; Name als Alternativtext-Titel. */
    private static XWPFTable table(XWPFDocument doc, String name, String[] heads, int[] widths, boolean sum) {
        XWPFTable table = doc.createTable(sum ? 3 : 2, heads.length);
        table.getCTTbl().getTblPr().addNewTblCaption().setVal(name);
        // w:tblGrid ist Pflicht; POI legt es nicht an
        var grid = table.getCTTbl().getTblGrid() != null ? table.getCTTbl().getTblGrid()
                : table.getCTTbl().addNewTblGrid();
        while (grid.sizeOfGridColArray() > 0) {
            grid.removeGridCol(0);
        }
        for (int width : widths) {
            grid.addNewGridCol().setW(BigInteger.valueOf(width));
        }
        table.setWidth("100%");
        for (int c = 0; c < heads.length; c++) {
            for (XWPFTableRow row : table.getRows()) {
                row.getCell(c).setWidth(String.valueOf(widths[c]));
            }
            ParagraphAlignment align = c == 0 || c == 1 && sum ? null : ParagraphAlignment.RIGHT;
            cell(table.getRow(0), c, heads[c], true, "FFFFFF", ACCENT, align);
            cell(table.getRow(1), c, "", false, null, null, align);
            if (sum) {
                String text = c == 0 ? "Summe ({anzahl} Positionen)" : c == heads.length - 1 ? "{weight:0.0 %}" : "";
                cell(table.getRow(2), c, text, true, null, LIGHT, c == heads.length - 1 ? ParagraphAlignment.RIGHT
                        : null);
            }
        }
        table.getRow(0).setRepeatHeader(true);
        return table;
    }

    private static void cell(XWPFTableRow row, int c, String text, boolean bold, String color, String fill,
                             ParagraphAlignment align) {
        var cell = row.getCell(c);
        XWPFParagraph p = cell.getParagraphs().getFirst();
        if (align != null) {
            p.setAlignment(align);
        }
        XWPFRun run = text(p, text, 9, bold, color);
        if (text.isEmpty()) {
            run.getCTR().removeT(0);
        }
        if (fill != null) {
            var tc = cell.getCTTc();
            var shd = (tc.isSetTcPr() ? tc.getTcPr() : tc.addNewTcPr()).addNewShd();
            shd.setVal(STShd.CLEAR);
            shd.setColor("auto");
            shd.setFill(fill);
        }
    }

    private static XWPFChart chart(XWPFDocument doc, String name) throws IOException, InvalidFormatException {
        XWPFRun run = doc.createParagraph().createRun();
        XWPFChart chart = doc.createChart(run, Units.toEMU(450), Units.toEMU(220));
        run.getCTR().getDrawingArray(0).getInlineArray(0).getDocPr().setName(name);
        return chart;
    }

    private static void lineChart(XWPFDocument doc) throws IOException, InvalidFormatException {
        XWPFChart chart = chart(doc, "chart_performance");
        String[] dates = {"31.08.2026", "30.09.2026", "31.10.2026"};
        var x = chart.createCategoryAxis(AxisPosition.BOTTOM);
        var y = chart.createValueAxis(AxisPosition.LEFT);
        y.setCrosses(AxisCrosses.AUTO_ZERO);
        var cats = XDDFDataSourcesFactory.fromArray(dates, chart.formatRange(new CellRangeAddress(1, 3, 0, 0)), 0);
        XDDFLineChartData lines = (XDDFLineChartData) chart.createData(ChartTypes.LINE, x, y);
        String[] titles = {"Fonds", "Benchmark"};
        String[] colors = {"2E86AB", "E07A2E"};
        for (int c = 1; c <= 2; c++) {
            var values = XDDFDataSourcesFactory.fromArray(new Double[] {100.0, 100.0 + c, 100.0 + 2 * c},
                    chart.formatRange(new CellRangeAddress(1, 3, c, c)), c);
            var series = (XDDFLineChartData.Series) lines.addSeries(cats, values);
            series.setTitle(titles[c - 1], chart.setSheetTitle(titles[c - 1], c));
            series.setSmooth(false);
            series.setMarkerStyle(MarkerStyle.NONE);
            var line = new XDDFLineProperties(solid(colors[c - 1]));
            line.setWidth(2.0);
            series.setLineProperties(line);
        }
        chart.plot(lines);
        chart.getOrAddLegend().setPosition(LegendPosition.BOTTOM);
        var group = chart.getCTChart().getPlotArea().getLineChartArray(0);
        if (group.getGrouping() == null) {
            group.addNewGrouping().setVal(org.openxmlformats.schemas.drawingml.x2006.chart.STGrouping.STANDARD);
        }
    }

    private static void barChart(XWPFDocument doc) throws IOException, InvalidFormatException {
        XWPFChart chart = chart(doc, "chart_risiko");
        String[] classes = {"Niedrig", "Mittel", "Hoch"};
        var x = chart.createCategoryAxis(AxisPosition.BOTTOM);
        var y = chart.createValueAxis(AxisPosition.LEFT);
        y.setCrosses(AxisCrosses.AUTO_ZERO);
        y.setNumberFormat("0 %");
        XDDFBarChartData bars = (XDDFBarChartData) chart.createData(ChartTypes.BAR, x, y);
        bars.setBarDirection(BarDirection.COL);
        bars.setBarGrouping(BarGrouping.CLUSTERED);
        var series = bars.addSeries(
                XDDFDataSourcesFactory.fromArray(classes, chart.formatRange(new CellRangeAddress(1, 3, 0, 0)), 0),
                XDDFDataSourcesFactory.fromArray(new Double[] {0.3, 0.4, 0.3},
                        chart.formatRange(new CellRangeAddress(1, 3, 1, 1)), 1));
        series.setTitle("Anteil", chart.setSheetTitle("Anteil", 1));
        series.setFillProperties(solid("2E86AB"));
        chart.plot(bars);
        for (var ser : chart.getCTChart().getPlotArea().getBarChartArray(0).getSerList()) {
            (ser.isSetInvertIfNegative() ? ser.getInvertIfNegative() : ser.addNewInvertIfNegative()).setVal(false);
        }
    }

    private static XDDFSolidFillProperties solid(String hex) {
        return new XDDFSolidFillProperties(XDDFColor.from(java.util.HexFormat.of().parseHex(hex)));
    }

    private static byte[] logo() throws IOException {
        BufferedImage image = new BufferedImage(240, 80, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(0xE8EEF4));
        g.fillRect(0, 0, 240, 80);
        g.setColor(new Color(0x1F3A5F));
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 22));
        g.drawString("Logo", 88, 48);
        g.dispose();
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(image, "png", png);
        return png.toByteArray();
    }
}
