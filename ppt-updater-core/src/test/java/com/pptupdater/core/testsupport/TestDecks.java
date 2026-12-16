package com.pptupdater.core.testsupport;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFShape;
import org.apache.poi.xslf.usermodel.XSLFSlide;
import org.apache.poi.xslf.usermodel.XSLFTextBox;
import org.apache.poi.xslf.usermodel.XSLFTextParagraph;
import org.apache.xmlbeans.XmlCursor;
import org.apache.xmlbeans.XmlObject;

/** Hilfsmittel, um Testvorlagen mit benannten Shapes zu erzeugen. */
public final class TestDecks {

    private TestDecks() {
    }

    /** Setzt den Namen eines Shapes wie im Auswahlbereich von PowerPoint (POI hat dafür keinen Setter). */
    public static <T extends XSLFShape> T name(T shape, String name) {
        XmlObject xml = shape.getXmlObject();
        try (XmlCursor cursor = xml.newCursor()) {
            // erstes p:cNvPr unterhalb des Shapes (bei sp, graphicFrame, grpSp, pic gleich aufgebaut)
            cursor.selectPath("declare namespace p='http://schemas.openxmlformats.org/presentationml/2006/main' "
                    + ".//p:cNvPr");
            if (!cursor.toNextSelection()) {
                throw new IllegalStateException("cNvPr nicht gefunden");
            }
            cursor.setAttributeText(new javax.xml.namespace.QName("name"), name);
        }
        return shape;
    }

    /** Textfeld mit einem Absatz aus den angegebenen Runs. */
    public static XSLFTextBox textBox(XSLFSlide slide, String name, String... runs) {
        XSLFTextBox box = name(slide.createTextBox(), name);
        box.setAnchor(new java.awt.Rectangle(50, 50, 400, 50));
        box.clearText();
        XSLFTextParagraph p = box.addNewTextParagraph();
        for (String run : runs) {
            p.addNewTextRun().setText(run);
        }
        return box;
    }

    /**
     * Tabelle mit Kopfzeile und Datenzeilen; jede Zeile 20 pt hoch. Die Kopfzeile ist fett,
     * die Datenzellen haben 11 pt.
     */
    public static org.apache.poi.xslf.usermodel.XSLFTable table(XSLFSlide slide, String name, String[] header,
                                                                String[]... rows) {
        var table = name(slide.createTable(), name);
        table.setAnchor(new java.awt.Rectangle(50, 150, 600, 0));
        var headerRow = table.addRow();
        headerRow.setHeight(20);
        for (String h : header) {
            var run = headerRow.addCell().setText(h);
            run.setBold(true);
        }
        for (String[] values : rows) {
            var row = table.addRow();
            row.setHeight(20);
            for (String v : values) {
                row.addCell().setText(v).setFontSize(11.0);
            }
        }
        for (int c = 0; c < header.length; c++) {
            table.setColumnWidth(c, 120);
        }
        return table;
    }

    /** Linienchart mit Datumsachse (Monatsstriche) wie in der Beispielvorlage, eine Reihe „Fonds“. */
    public static void dateChart(XMLSlideShow show, XSLFSlide slide, String name, java.time.LocalDate first,
                                 Double[] values) {
        var chart = show.createChart();
        slide.addChart(chart, new java.awt.geom.Rectangle2D.Double(0, 0, 6_000_000, 4_000_000));
        var tree = slide.getXmlObject().getCSld().getSpTree();
        tree.getGraphicFrameArray(tree.sizeOfGraphicFrameArray() - 1).getNvGraphicFramePr().getCNvPr().setName(name);
        ExampleShowcase.dateLineChart(chart, first, values.length, "dd.mm.yy", new String[] {"Fonds"},
                new java.awt.Color[] {java.awt.Color.BLUE}, new Double[][] {values});
    }

    /**
     * Nativer Chart über XDDF, wie ihn PowerPoint anlegt: Kategorien in Spalte A, Reihen ab
     * Spalte B, Kopfzeile mit Reihennamen, eingebettete Arbeitsmappe. Kategorien als String[]
     * ergeben Text-Kategorien, als Double[] Zahl-Kategorien (z. B. für Punktdiagramme).
     */
    public static void chart(XMLSlideShow show, XSLFSlide slide, String name,
                             org.apache.poi.xddf.usermodel.chart.ChartTypes type, Object[] categories,
                             java.util.LinkedHashMap<String, Double[]> series) {
        var chart = show.createChart();
        slide.addChart(chart, new java.awt.geom.Rectangle2D.Double(0, 0, 6_000_000, 4_000_000));
        var tree = slide.getXmlObject().getCSld().getSpTree();
        tree.getGraphicFrameArray(tree.sizeOfGraphicFrameArray() - 1).getNvGraphicFramePr().getCNvPr().setName(name);

        boolean pie = type == org.apache.poi.xddf.usermodel.chart.ChartTypes.PIE;
        var x = pie ? null : type == org.apache.poi.xddf.usermodel.chart.ChartTypes.SCATTER
                ? chart.createValueAxis(org.apache.poi.xddf.usermodel.chart.AxisPosition.BOTTOM)
                : chart.createCategoryAxis(org.apache.poi.xddf.usermodel.chart.AxisPosition.BOTTOM);
        var y = pie ? null : chart.createValueAxis(org.apache.poi.xddf.usermodel.chart.AxisPosition.LEFT);
        var data = chart.createData(type, x, y);
        var catRange = chart.formatRange(new org.apache.poi.ss.util.CellRangeAddress(1, categories.length, 0, 0));
        org.apache.poi.xddf.usermodel.chart.XDDFDataSource<?> cats = categories instanceof Double[] d
                ? org.apache.poi.xddf.usermodel.chart.XDDFDataSourcesFactory.fromArray(d, catRange, 0)
                : org.apache.poi.xddf.usermodel.chart.XDDFDataSourcesFactory.fromArray((String[]) categories, catRange, 0);
        int col = 1;
        for (var e : series.entrySet()) {
            var range = chart.formatRange(new org.apache.poi.ss.util.CellRangeAddress(1, e.getValue().length, col, col));
            var values = org.apache.poi.xddf.usermodel.chart.XDDFDataSourcesFactory.fromArray(e.getValue(), range, col);
            data.addSeries(cats, values).setTitle(e.getKey(), chart.setSheetTitle(e.getKey(), col));
            col++;
        }
        chart.plot(data);
    }

    /** Schreibt und liest die Präsentation neu ein, wie bei einem echten Lauf. */
    public static XMLSlideShow roundTrip(XMLSlideShow show) throws IOException {
        return new XMLSlideShow(new ByteArrayInputStream(bytes(show)));
    }

    public static byte[] bytes(XMLSlideShow show) throws IOException {
        var out = new ByteArrayOutputStream();
        show.write(out);
        return out.toByteArray();
    }
}
