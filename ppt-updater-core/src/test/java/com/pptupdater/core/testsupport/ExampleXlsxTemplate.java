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
 * Creates {@code examples/RiskReport_Template.xlsx}, the Excel template of the demo ({@code risk-report.json}). It
 * shows all targets of a workbook:
 *
 * <ul>
 *   <li>Sheet "Report": placeholders in cells and footer (text binding on the whole sheet), named single cell
 *       {@code kf_volatility}, Excel table {@code tbl_key_figures} with a formula below it that grows with the
 *       table, two charts and a logo.</li>
 *   <li>Sheet "Positions": named range {@code positions} with a header row, a sample row and a totals row with
 *       formulas.</li>
 *   <li>Sheet "Data": cells the charts refer to (overwritten during the run).</li>
 * </ul>
 */
public final class ExampleXlsxTemplate {

    /** Accent color of the demo. */
    private static final byte[] ACCENT = {(byte) 0x1F, (byte) 0x3A, (byte) 0x5F};
    private static final byte[] LIGHT = {(byte) 0xE8, (byte) 0xEE, (byte) 0xF4};

    private ExampleXlsxTemplate() {
    }

    public static void main(String[] args) throws IOException {
        Path target = Path.of(args.length > 0 ? args[0] : "examples/RiskReport_Template.xlsx");
        try (XSSFWorkbook workbook = create(); OutputStream out = Files.newOutputStream(target)) {
            workbook.write(out);
        }
        System.out.println("Excel template written: " + target.toAbsolutePath());
    }

    public static XSSFWorkbook create() throws IOException {
        XSSFWorkbook wb = new XSSFWorkbook();
        Styles s = new Styles(wb);
        XSSFSheet report = wb.createSheet("Report");
        XSSFSheet positions = wb.createSheet("Positions");
        XSSFSheet data = wb.createSheet("Data");

        // --- Report ------------------------------------------------------------------------------------------
        report.setColumnWidth(0, 30 * 256);
        report.setColumnWidth(1, 14 * 256);
        report.setColumnWidth(2, 18 * 256);
        text(report, 0, 0, "Risk report {fund_name}", s.title);
        text(report, 1, 0, "Fund {fundId} · as of {asOfDate}", s.subtitle);
        text(report, 3, 0, "Volatility year to date", s.label);
        XSSFRow kpi = report.createRow(3);
        kpi.createCell(1).setCellValue(0);
        kpi.getCell(1).setCellStyle(s.percentBold);
        name(wb, "kf_volatility", "Report!$B$4");

        XSSFRow header = report.createRow(5);
        String[] heads = {"Key figure", "Month", "Year to date"};
        for (int c = 0; c < heads.length; c++) {
            header.createCell(c).setCellValue(heads[c]);
        }
        for (int r = 6; r <= 7; r++) {
            XSSFRow row = report.createRow(r);
            row.createCell(0).setCellValue(r == 6 ? "Performance" : "Volatility");
            row.createCell(1).setCellValue(0);
            row.createCell(2).setCellValue(0);
            row.getCell(1).setCellStyle(s.percent);
            row.getCell(2).setCellStyle(s.percent);
        }
        XSSFTable table = report.createTable(new AreaReference("A6:C8", SpreadsheetVersion.EXCEL2007));
        table.setName("tbl_key_figures");
        table.setDisplayName("tbl_key_figures");
        table.getCTTable().addNewTableStyleInfo().setName("TableStyleMedium2");
        table.getCTTable().getTableStyleInfo().setShowRowStripes(true);
        table.updateHeaders();
        text(report, 9, 0, "Number of key figures", s.note);
        report.getRow(9).createCell(1).setCellFormula("COUNTA(A7:A8)");
        report.getOddFooter().setCenter("{fund_name} · as of {asOfDate}");
        // print: landscape, one page wide (table, charts and logo side by side)
        report.setFitToPage(true);
        report.getPrintSetup().setLandscape(true);
        report.getPrintSetup().setFitWidth((short) 1);
        report.getPrintSetup().setFitHeight((short) 1);

        // --- Positions ---------------------------------------------------------------------------------------
        int[] widths = {16, 28, 16, 10, 20};
        String[] posHeads = {"Asset class", "Position", "ISIN", "Weight", "Market value EUR m"};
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
        sum.createCell(0).setCellValue("Total ({count} positions)");
        sum.createCell(1);
        sum.createCell(2);
        sum.createCell(3).setCellFormula("SUM(D2:D2)");
        sum.createCell(4).setCellFormula("SUM(E2:E2)");
        for (int c = 0; c < posHeads.length; c++) {
            sum.getCell(c).setCellStyle(c == 3 ? s.percentSum : c == 4 ? s.amountSum : s.sum);
        }
        name(wb, "positions", "Positions!$A$1:$E$3");
        positions.createFreezePane(0, 1);

        // --- Data (chart data, overwritten during the run) -----------------------------------------------------
        String[] dataHeads = {"Date", "Fund", "Benchmark", "", "Risk class", "Share"};
        XSSFRow dataHeader = data.createRow(0);
        for (int c = 0; c < dataHeads.length; c++) {
            if (!dataHeads[c].isEmpty()) {
                dataHeader.createCell(c).setCellValue(dataHeads[c]);
            }
        }
        String[] classes = {"Low", "Medium", "High"};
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
            series.setTitle(c == 1 ? "Fund" : "Benchmark", new CellReference(data.getSheetName(), 0, c, true, true));
            series.setSmooth(false);
            series.setMarkerStyle(org.apache.poi.xddf.usermodel.chart.MarkerStyle.NONE);
            series.setLineProperties(line(c == 1 ? "2E86AB" : "E07A2E"));
        }
        chart.plot(lines);
        chart.getOrAddLegend().setPosition(LegendPosition.BOTTOM);
        chart.setTitleText("Performance (indexed)");
        chart.setAutoTitleDeleted(false);
        // c:grouping is mandatory in c:lineChart, POI does not create it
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
        series.setTitle("Share", new CellReference(data.getSheetName(), 0, 5, true, true));
        series.setFillProperties(solid("2E86AB"));
        chart.plot(bars);
        chart.setTitleText("Risk classes");
        chart.setAutoTitleDeleted(false);
        var plot = chart.getCTChart().getPlotArea();
        for (var ser : plot.getBarChartArray(0).getSerList()) {
            (ser.isSetInvertIfNegative() ? ser.getInvertIfNegative() : ser.addNewInvertIfNegative()).setVal(false);
        }
        nameFrame(drawing, "chart_risk");
    }

    /** Solid fill; without it some programs (e.g. LibreOffice) do not draw the series. */
    private static org.apache.poi.xddf.usermodel.XDDFSolidFillProperties solid(String hex) {
        return new org.apache.poi.xddf.usermodel.XDDFSolidFillProperties(
                org.apache.poi.xddf.usermodel.XDDFColor.from(java.util.HexFormat.of().parseHex(hex)));
    }

    private static org.apache.poi.xddf.usermodel.XDDFLineProperties line(String hex) {
        var line = new org.apache.poi.xddf.usermodel.XDDFLineProperties(solid(hex));
        line.setWidth(2.0);
        return line;
    }

    /** Name of the most recently created graphic frame (selection pane in Excel). */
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

    /** Cell styles of the template. */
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
