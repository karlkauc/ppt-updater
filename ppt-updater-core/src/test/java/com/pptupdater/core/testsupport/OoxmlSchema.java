package com.pptupdater.core.testsupport;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFChart;
import org.apache.poi.xslf.usermodel.XSLFSlide;
import org.apache.xmlbeans.XmlError;
import org.apache.xmlbeans.XmlObject;
import org.apache.xmlbeans.XmlOptions;

/**
 * Prüft Folien und Charts einer Präsentation gegen das OOXML-Schema. Verstöße, die POI und LibreOffice
 * stillschweigend hinnehmen (z. B. ein fehlendes {@code c:grouping} oder verschachtelte Elemente), lassen
 * PowerPoint die Datei „reparieren“ – dabei gehen ganze Folien verloren.
 */
public final class OoxmlSchema {

    private OoxmlSchema() {
    }

    /**
     * Schema-Verstöße einer Datei als lesbare Zeilen; leer, wenn alles gültig ist. PowerPoint: Folien und Charts;
     * Excel: Arbeitsmappe, Blätter, Tabellen, Zeichnungen und Charts.
     */
    public static List<String> violations(Path file) throws IOException {
        if (file.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".docx")) {
            try (InputStream in = Files.newInputStream(file);
                 var document = new org.apache.poi.xwpf.usermodel.XWPFDocument(in)) {
                return violations(document);
            }
        }
        if (file.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".xlsx")) {
            try (InputStream in = Files.newInputStream(file);
                 var workbook = new org.apache.poi.xssf.usermodel.XSSFWorkbook(in)) {
                return violations(workbook);
            }
        }
        try (InputStream in = Files.newInputStream(file); var show = new XMLSlideShow(in)) {
            return violations(show);
        }
    }

    /** Schema-Verstöße eines Word-Dokuments: Haupttext, Kopf- und Fußzeilen, Charts. */
    public static List<String> violations(org.apache.poi.xwpf.usermodel.XWPFDocument document) {
        List<String> out = new ArrayList<>();
        check("/word/document.xml", document.getDocument(), out);
        for (var header : document.getHeaderList()) {
            check(header.getPackagePart().getPartName().getName(), header._getHdrFtr(), out);
        }
        for (var footer : document.getFooterList()) {
            check(footer.getPackagePart().getPartName().getName(), footer._getHdrFtr(), out);
        }
        for (var chart : document.getCharts()) {
            check(chart.getPackagePart().getPartName().getName(), chart.getCTChartSpace(), out);
        }
        return out;
    }

    /** Schema-Verstöße einer Arbeitsmappe. */
    public static List<String> violations(org.apache.poi.xssf.usermodel.XSSFWorkbook workbook) {
        List<String> out = new ArrayList<>();
        check("/xl/workbook.xml", workbook.getCTWorkbook(), out);
        check("/xl/styles.xml", workbook.getStylesSource().getCTStylesheet(), out);
        for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
            var sheet = workbook.getSheetAt(i);
            check(sheet.getPackagePart().getPartName().getName(), sheet.getCTWorksheet(), out);
            for (var table : sheet.getTables()) {
                check(table.getPackagePart().getPartName().getName(), table.getCTTable(), out);
            }
            var drawing = sheet.getDrawingPatriarch();
            if (drawing != null) {
                check(drawing.getPackagePart().getPartName().getName(), drawing.getCTDrawing(), out);
                for (var chart : drawing.getCharts()) {
                    check(chart.getPackagePart().getPartName().getName(), chart.getCTChartSpace(), out);
                }
            }
        }
        return out;
    }

    /** Schema-Verstöße aller Folien und Charts als lesbare Zeilen; leer, wenn alles gültig ist. */
    public static List<String> violations(XMLSlideShow show) {
        List<String> out = new ArrayList<>();
        for (XSLFSlide slide : show.getSlides()) {
            check(slide.getPackagePart().getPartName().getName(), slide.getXmlObject(), out);
        }
        for (XSLFChart chart : show.getCharts()) {
            check(chart.getPackagePart().getPartName().getName(), chart.getCTChartSpace(), out);
        }
        return out;
    }

    private static void check(String part, XmlObject xml, List<String> out) {
        List<XmlError> errors = new ArrayList<>();
        if (!xml.validate(new XmlOptions().setErrorListener(errors))) {
            errors.forEach(e -> out.add(part + ": " + e.getMessage()));
        }
    }
}
