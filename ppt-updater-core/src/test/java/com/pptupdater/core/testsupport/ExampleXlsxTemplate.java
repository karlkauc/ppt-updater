package com.pptupdater.core.testsupport;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import javax.imageio.ImageIO;
import org.apache.poi.ss.SpreadsheetVersion;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.util.AreaReference;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xddf.usermodel.chart.AxisCrosses;
import org.apache.poi.xddf.usermodel.chart.AxisPosition;
import org.apache.poi.xddf.usermodel.chart.BarDirection;
import org.apache.poi.xddf.usermodel.chart.BarGrouping;
import org.apache.poi.xddf.usermodel.chart.ChartTypes;
import org.apache.poi.xddf.usermodel.chart.LegendPosition;
import org.apache.poi.xddf.usermodel.chart.XDDFBarChartData;
import org.apache.poi.xddf.usermodel.chart.XDDFDataSourcesFactory;
import org.apache.poi.xddf.usermodel.chart.XDDFLineChartData;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFChart;
import org.apache.poi.xssf.usermodel.XSSFClientAnchor;
import org.apache.poi.xssf.usermodel.XSSFDrawing;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFGraphicFrame;
import org.apache.poi.xssf.usermodel.XSSFName;
import org.apache.poi.xssf.usermodel.XSSFPicture;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFTable;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * Erzeugt {@code examples/Risikobericht_Template.xlsx}, die Excel-Vorlage der Demo ({@code risikobericht.json}). Sie
 * zeigt alle Ziele einer Arbeitsmappe:
 *
 * <ul>
 *   <li>Blatt „Bericht“: Platzhalter in Zellen und Fußzeile (Text-Binding auf das ganze Blatt), benannte
 *       Einzelzelle {@code kz_volatilitaet}, Excel-Tabelle {@code tbl_kennzahlen} mit einer Formel darunter, die mit
 *       der Tabelle wächst, zwei Charts und ein Logo.</li>
 *   <li>Blatt „Positionen“: benannter Bereich {@code positionen} mit Kopfzeile, einer Musterzeile und einer
 *       Summenzeile mit Formeln.</li>
 *   <li>Blatt „Daten“: Zellen, auf die die Charts verweisen (wird beim Lauf überschrieben).</li>
 * </ul>
 */
public final class ExampleXlsxTemplate {

    /** Akzentfarbe der Demo. */
    private static final byte[] ACCENT = {(byte) 0x1F, (byte) 0x3A, (byte) 0x5F};
    private static final byte[] LIGHT = {(byte) 0xE8, (byte) 0xEE, (byte) 0xF4};

    private ExampleXlsxTemplate() {
    }

    public static void main(String[] args) throws IOException {
        Path target = Path.of(args.length > 0 ? args[0] : "examples/Risikobericht_Template.xlsx");
        try (XSSFWorkbook workbook = create(); OutputStream out = Files.newOutputStream(target)) {
            workbook.write(out);
        }
        System.out.println("Excel-Vorlage geschrieben: " + target.toAbsolutePath());
    }

    public static XSSFWorkbook create() throws IOException {
        XSSFWorkbook wb = new XSSFWorkbook();
        Styles s = new Styles(wb);
        XSSFSheet report = wb.createSheet("Bericht");
        XSSFSheet positions = wb.createSheet("Positionen");
        XSSFSheet data = wb.createSheet("Daten");

        // --- Bericht -----------------------------------------------------------------------------------------
        report.setColumnWidth(0, 30 * 256);
        report.setColumnWidth(1, 14 * 256);
        report.setColumnWidth(2, 18 * 256);
        text(report, 0, 0, "Risikobericht {fund_name}", s.title);
        text(report, 1, 0, "Fonds {fundId} · Stand {stichtag}", s.subtitle);
        text(report, 3, 0, "Volatilität seit Jahresbeginn", s.label);
        XSSFRow kpi = report.createRow(3);
        kpi.createCell(1).setCellValue(0);
        kpi.getCell(1).setCellStyle(s.percentBold);
        name(wb, "kz_volatilitaet", "Bericht!$B$4");

        XSSFRow header = report.createRow(5);
        String[] heads = {"Kennzahl", "Monat", "seit Jahresbeginn"};
        for (int c = 0; c < heads.length; c++) {
            header.createCell(c).setCellValue(heads[c]);
        }
        for (int r = 6; r <= 7; r++) {
            XSSFRow row = report.createRow(r);
            row.createCell(0).setCellValue(r == 6 ? "Wertentwicklung" : "Volatilität");
            row.createCell(1).setCellValue(0);
            row.createCell(2).setCellValue(0);
            row.getCell(1).setCellStyle(s.percent);
            row.getCell(2).setCellStyle(s.percent);
        }
        XSSFTable table = report.createTable(new AreaReference("A6:C8", SpreadsheetVersion.EXCEL2007));
        table.setName("tbl_kennzahlen");
        table.setDisplayName("tbl_kennzahlen");
        table.getCTTable().addNewTableStyleInfo().setName("TableStyleMedium2");
        table.getCTTable().getTableStyleInfo().setShowRowStripes(true);
        table.updateHeaders();
        text(report, 9, 0, "Anzahl Kennzahlen", s.note);
        report.getRow(9).createCell(1).setCellFormula("COUNTA(A7:A8)");
        report.getOddFooter().setCenter("{fund_name} · Stand {stichtag}");
        // Druck: Querformat, eine Seite breit (Tabelle, Charts und Logo nebeneinander)
        report.setFitToPage(true);
        report.getPrintSetup().setLandscape(true);
        report.getPrintSetup().setFitWidth((short) 1);
        report.getPrintSetup().setFitHeight((short) 1);

        // --- Positionen --------------------------------------------------------------------------------------
        int[] widths = {16, 28, 16, 10, 20};
        String[] posHeads = {"Anlageklasse", "Position", "ISIN", "Gewicht", "Marktwert Mio. EUR"};
        XSSFRow posHeader = positions.createRow(0);
        for (int c = 0; c < posHeads.length; c++) {
            positions.setColumnWidth(c, widths[c] * 256);
            posHeader.createCell(c).setCellValue(posHeads[c]);
            posHeader.getCell(c).setCellStyle(s.header);
        }
        XSSFRow template = positions.createRow(1);
        for (int c = 0; c < posHeads.length; c++) {
            template.createCell(c).setCellStyle(c == 3 ? s.percentCell : c == 4 ? s.amountCell : s.cell);
        }
        XSSFRow sum = positions.createRow(2);
        sum.createCell(0).setCellValue("Summe ({anzahl} Positionen)");
        sum.createCell(1);
        sum.createCell(2);
        sum.createCell(3).setCellFormula("SUM(D2:D2)");
        sum.createCell(4).setCellFormula("SUM(E2:E2)");
        for (int c = 0; c < posHeads.length; c++) {
            sum.getCell(c).setCellStyle(c == 3 ? s.percentSum : c == 4 ? s.amountSum : s.sum);
        }
        name(wb, "positionen", "Positionen!$A$1:$E$3");
        positions.createFreezePane(0, 1);

        // --- Daten (Chartdaten, werden beim Lauf überschrieben) ------------------------------------------------
        String[] dataHeads = {"Datum", "Fonds", "Benchmark", "", "Risikoklasse", "Anteil"};
        XSSFRow dataHeader = data.createRow(0);
        for (int c = 0; c < dataHeads.length; c++) {
            if (!dataHeads[c].isEmpty()) {
                dataHeader.createCell(c).setCellValue(dataHeads[c]);
            }
        }
        String[] classes = {"Niedrig", "Mittel", "Hoch"};
        for (int r = 1; r <= 3; r++) {
            XSSFRow row = data.createRow(r);
            row.createCell(0).setCellValue(LocalDate.of(2026, 7 + r, 1));
            row.getCell(0).setCellStyle(s.date);
            row.createCell(1).setCellValue(100 + r);
            row.createCell(2).setCellValue(100 + r / 2.0);
            row.createCell(4).setCellValue(classes[r - 1]);
            row.createCell(5).setCellValue(1.0 / 3);
            row.getCell(5).setCellStyle(s.percent);
        }
        data.setColumnWidth(0, 12 * 256);

        XSSFDrawing drawing = report.createDrawingPatriarch();
        lineChart(drawing, data);
        barChart(drawing, data);
        logo(wb, drawing);
        wb.setActiveSheet(0);
        return wb;
    }

    private static void lineChart(XSSFDrawing drawing, XSSFSheet data) {
        XSSFChart chart = drawing.createChart(drawing.createAnchor(0, 0, 0, 0, 4, 2, 12, 18));
        var x = chart.createCategoryAxis(AxisPosition.BOTTOM);
        var y = chart.createValueAxis(AxisPosition.LEFT);
        y.setCrosses(AxisCrosses.AUTO_ZERO);
        var dates = XDDFDataSourcesFactory.fromNumericCellRange(data, new CellRangeAddress(1, 3, 0, 0));
        XDDFLineChartData lines = (XDDFLineChartData) chart.createData(ChartTypes.LINE, x, y);
        for (int c = 1; c <= 2; c++) {
            var series = (XDDFLineChartData.Series) lines.addSeries(dates, XDDFDataSourcesFactory.fromNumericCellRange(data,
                    new CellRangeAddress(1, 3, c, c)));
            series.setTitle(c == 1 ? "Fonds" : "Benchmark", new CellReference(data.getSheetName(), 0, c, true, true));
            series.setSmooth(false);
            series.setMarkerStyle(org.apache.poi.xddf.usermodel.chart.MarkerStyle.NONE);
            series.setLineProperties(line(c == 1 ? "2E86AB" : "E07A2E"));
        }
        chart.plot(lines);
        chart.getOrAddLegend().setPosition(LegendPosition.BOTTOM);
        chart.setTitleText("Wertentwicklung (indexiert)");
        chart.setAutoTitleDeleted(false);
        // c:grouping ist in c:lineChart Pflicht, POI legt es nicht an
        var group = chart.getCTChart().getPlotArea().getLineChartArray(0);
        if (group.getGrouping() == null) {
            group.addNewGrouping().setVal(org.openxmlformats.schemas.drawingml.x2006.chart.STGrouping.STANDARD);
        }
        nameFrame(drawing, "chart_performance");
    }

    private static void barChart(XSSFDrawing drawing, XSSFSheet data) {
        XSSFChart chart = drawing.createChart(drawing.createAnchor(0, 0, 0, 0, 4, 19, 12, 34));
        var x = chart.createCategoryAxis(AxisPosition.BOTTOM);
        var y = chart.createValueAxis(AxisPosition.LEFT);
        y.setCrosses(AxisCrosses.AUTO_ZERO);
        y.setNumberFormat("0 %");
        XDDFBarChartData bars = (XDDFBarChartData) chart.createData(ChartTypes.BAR, x, y);
        bars.setBarDirection(BarDirection.COL);
        bars.setBarGrouping(BarGrouping.CLUSTERED);
        var series = bars.addSeries(XDDFDataSourcesFactory.fromStringCellRange(data, new CellRangeAddress(1, 3, 4, 4)),
                XDDFDataSourcesFactory.fromNumericCellRange(data, new CellRangeAddress(1, 3, 5, 5)));
        series.setTitle("Anteil", new CellReference(data.getSheetName(), 0, 5, true, true));
        series.setFillProperties(solid("2E86AB"));
        chart.plot(bars);
        chart.setTitleText("Risikoklassen");
        chart.setAutoTitleDeleted(false);
        var plot = chart.getCTChart().getPlotArea();
        for (var ser : plot.getBarChartArray(0).getSerList()) {
            (ser.isSetInvertIfNegative() ? ser.getInvertIfNegative() : ser.addNewInvertIfNegative()).setVal(false);
        }
        nameFrame(drawing, "chart_risiko");
    }

    /** Volltonfarbe; ohne sie zeichnen manche Programme (z. B. LibreOffice) die Reihe nicht. */
    private static org.apache.poi.xddf.usermodel.XDDFSolidFillProperties solid(String hex) {
        return new org.apache.poi.xddf.usermodel.XDDFSolidFillProperties(
                org.apache.poi.xddf.usermodel.XDDFColor.from(java.util.HexFormat.of().parseHex(hex)));
    }

    private static org.apache.poi.xddf.usermodel.XDDFLineProperties line(String hex) {
        var line = new org.apache.poi.xddf.usermodel.XDDFLineProperties(solid(hex));
        line.setWidth(2.0);
        return line;
    }

    /** Name des zuletzt angelegten Grafikrahmens (Auswahlbereich in Excel). */
    private static void nameFrame(XSSFDrawing drawing, String name) {
        var shapes = drawing.getShapes();
        for (int i = shapes.size() - 1; i >= 0; i--) {
            if (shapes.get(i) instanceof XSSFGraphicFrame frame) {
                frame.setName(name);
                return;
            }
        }
    }

    private static void logo(XSSFWorkbook wb, XSSFDrawing drawing) throws IOException {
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
        int index = wb.addPicture(png.toByteArray(), XSSFWorkbook.PICTURE_TYPE_PNG);
        XSSFClientAnchor anchor = drawing.createAnchor(0, 0, 0, 0, 13, 0, 16, 4);
        XSSFPicture picture = drawing.createPicture(anchor, index);
        picture.getCTPicture().getNvPicPr().getCNvPr().setName("img_logo");
    }

    private static void text(XSSFSheet sheet, int row, int col, String value, XSSFCellStyle style) {
        XSSFRow r = sheet.getRow(row) != null ? sheet.getRow(row) : sheet.createRow(row);
        r.createCell(col).setCellValue(value);
        r.getCell(col).setCellStyle(style);
    }

    private static void name(XSSFWorkbook wb, String name, String formula) {
        XSSFName n = wb.createName();
        n.setNameName(name);
        n.setRefersToFormula(formula);
    }

    /** Formatvorlagen der Vorlage. */
    private static final class Styles {
        final XSSFCellStyle title;
        final XSSFCellStyle subtitle;
        final XSSFCellStyle label;
        final XSSFCellStyle note;
        final XSSFCellStyle percent;
        final XSSFCellStyle percentBold;
        final XSSFCellStyle date;
        final XSSFCellStyle header;
        final XSSFCellStyle cell;
        final XSSFCellStyle percentCell;
        final XSSFCellStyle amountCell;
        final XSSFCellStyle sum;
        final XSSFCellStyle percentSum;
        final XSSFCellStyle amountSum;

        Styles(XSSFWorkbook wb) {
            var formats = wb.createDataFormat();
            XSSFFont big = wb.createFont();
            big.setBold(true);
            big.setFontHeightInPoints((short) 16);
            big.setColor(com.pptupdater.core.xlsx.XlsxCells.color(ACCENT));
            XSSFFont bold = wb.createFont();
            bold.setBold(true);
            XSSFFont white = wb.createFont();
            white.setBold(true);
            white.setColor(com.pptupdater.core.xlsx.XlsxCells.color(new byte[] {(byte) 0xFF, (byte) 0xFF, (byte) 0xFF}));
            XSSFFont grey = wb.createFont();
            grey.setItalic(true);
            grey.setColor(com.pptupdater.core.xlsx.XlsxCells.color(new byte[] {(byte) 0x6B, (byte) 0x72, (byte) 0x80}));

            title = wb.createCellStyle();
            title.setFont(big);
            subtitle = wb.createCellStyle();
            label = wb.createCellStyle();
            label.setFont(bold);
            note = wb.createCellStyle();
            note.setFont(grey);
            percent = wb.createCellStyle();
            percent.setDataFormat(formats.getFormat("0.00 %"));
            percentBold = wb.createCellStyle();
            percentBold.setDataFormat(formats.getFormat("0.00 %"));
            percentBold.setFont(bold);
            date = wb.createCellStyle();
            date.setDataFormat(formats.getFormat("dd.mm.yyyy"));

            header = wb.createCellStyle();
            header.setFont(white);
            header.setFillForegroundColor(com.pptupdater.core.xlsx.XlsxCells.color(ACCENT));
            header.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            cell = wb.createCellStyle();
            cell.setBorderBottom(BorderStyle.HAIR);
            percentCell = wb.createCellStyle();
            percentCell.cloneStyleFrom(cell);
            percentCell.setDataFormat(formats.getFormat("0.0 %"));
            amountCell = wb.createCellStyle();
            amountCell.cloneStyleFrom(cell);
            amountCell.setDataFormat(formats.getFormat("#,##0.0"));
            sum = wb.createCellStyle();
            sum.setFont(bold);
            sum.setFillForegroundColor(com.pptupdater.core.xlsx.XlsxCells.color(LIGHT));
            sum.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            sum.setBorderTop(BorderStyle.THIN);
            percentSum = wb.createCellStyle();
            percentSum.cloneStyleFrom(sum);
            percentSum.setDataFormat(formats.getFormat("0.0 %"));
            amountSum = wb.createCellStyle();
            amountSum.cloneStyleFrom(sum);
            amountSum.setDataFormat(formats.getFormat("#,##0.0"));
        }
    }
}
