package com.pptupdater.core.binding;

import static org.assertj.core.api.Assertions.assertThat;

import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.config.BindingType;
import com.pptupdater.core.pptx.NamedShape;
import com.pptupdater.core.config.ColorConfig;
import com.pptupdater.core.config.SizeConfig;
import com.pptupdater.core.config.TextRows;
import com.pptupdater.core.data.QueryResult;
import com.pptupdater.core.format.ValueFormatter;
import com.pptupdater.core.pptx.ShapeIndex;
import com.pptupdater.core.pptx.TableXml;
import com.pptupdater.core.pptx.TextXml;
import com.pptupdater.core.testsupport.TestDecks;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFAutoShape;
import org.apache.poi.xslf.usermodel.XSLFTable;
import org.apache.poi.xslf.usermodel.XSLFTextShape;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Package H: paragraphs per row, line breaks, links, rules for texts and shapes, shapes, tables. */
class TextShapeTableFeaturesTest {

    private XMLSlideShow show = new XMLSlideShow();
    private final BindingReport report = new BindingReport();

    @AfterEach
    void close() throws Exception {
        show.close();
    }

    private static QueryResult result(List<String> columns, Object[]... rows) {
        return new QueryResult(columns, Arrays.stream(rows).map(Arrays::asList).toList());
    }

    private static BindingConfig binding(String shape, BindingType type, List<String> rules, TextRows rows,
                                         Map<String, String> links, String link, SizeConfig size, String altText,
                                         boolean dynamic, List<String> merge, Integer footer) {
        return new BindingConfig(shape, type, "db", "SELECT …", null, null, null, false, rules, null, null, null,
                null, null, rows, links, link, size, altText, dynamic, merge, footer);
    }

    private XMLSlideShow reload() throws Exception {
        XMLSlideShow loaded = TestDecks.roundTrip(show);
        show.close();
        show = loaded;
        return show;
    }

    private void apply(Binder<NamedShape> binder, String shape, BindingConfig binding, QueryResult result) throws Exception {
        binder.apply(ShapeIndex.of(show).find(shape), binding, new BindingData(Map.of("asOfDate", "31.10.2026"),
                result, null, new ColorConfig(Map.of("ci-red", "C00000"), null, null, null)), new ValueFormatter(),
                report);
    }

    /** Checks the XML against the OOXML schema (PowerPoint is stricter than LibreOffice). */
    private static void assertValid(org.apache.xmlbeans.XmlObject xml) {
        List<org.apache.xmlbeans.XmlError> errors = new java.util.ArrayList<>();
        boolean valid = xml.validate(new org.apache.xmlbeans.XmlOptions().setErrorListener(errors));
        assertThat(errors).as("Schemafehler").isEmpty();
        assertThat(valid).isTrue();
    }

    private String text(String shape) {
        return ((XSLFTextShape) ShapeIndex.of(show).find(shape).getFirst().shape()).getText();
    }

    @Test
    void repeatsParagraphPerRowAndKeepsOtherParagraphs() throws Exception {
        var box = TestDecks.textBox(show.createSlide(), "txt_liste", "Stand {asOfDate}");
        box.addNewTextParagraph().addNewTextRun().setText("{fund_name}: {nav}");
        reload();
        apply(new TextBinder(), "txt_liste", binding("txt_liste", BindingType.TEXT, null, TextRows.PARAGRAPHS, null,
                null, null, null, false, null, null), result(List.of("FUND_NAME", "NAV"),
                new Object[] {"Equities", new BigDecimal("101.5")}, new Object[] {"Renten", new BigDecimal("99")}));

        reload();
        assertThat(text("txt_liste")).isEqualTo("Stand 31.10.2026\nEquities: 101,50\nRenten: 99");
        assertThat(report.warnings()).isEmpty();
    }

    @Test
    void splitsLineBreaksAndLinksPlaceholder() throws Exception {
        TestDecks.textBox(show.createSlide(), "txt", "Fonds: {fund_name} – {hinweis}");
        reload();
        apply(new TextBinder(), "txt", binding("txt", BindingType.TEXT, null, null,
                Map.of("fund_name", "url"), null, null, null, false, null, null),
                result(List.of("FUND_NAME", "HINWEIS", "URL"),
                        new Object[] {"Global Equity", "Zeile 1\nZeile 2", "https://example.com/f001"}));

        var paragraph = ((XSLFTextShape) ShapeIndex.of(show).find("txt").getFirst().shape()).getTextParagraphs()
                .getFirst().getXmlObject();
        assertThat(paragraph.sizeOfBrArray()).isEqualTo(1);
        assertValid(paragraph);
        var linked = paragraph.getRList().stream().filter(r -> r.isSetRPr() && r.getRPr().isSetHlinkClick())
                .toList();
        assertThat(linked).singleElement().satisfies(r -> assertThat(r.getT()).isEqualTo("Global Equity"));
        reload();
        assertThat(text("txt")).isEqualTo("Fonds: Global Equity – Zeile 1\nZeile 2");
        boolean found = false;
        for (var rel : show.getSlides().getFirst().getPackagePart().getRelationships()) {
            found |= rel.getTargetURI().toString().equals("https://example.com/f001");
        }
        assertThat(found).isTrue();
    }

    @Test
    void textRulesColorTheShape() throws Exception {
        TestDecks.textBox(show.createSlide(), "txt", "{wert}");
        reload();
        apply(new TextBinder(), "txt", binding("txt", BindingType.TEXT, List.of("wert < 0: color=ci-red, bold"),
                null, null, null, null, null, false, null, null), result(List.of("WERT"), new Object[] {-1}));

        var run = ((XSLFTextShape) ShapeIndex.of(show).find("txt").getFirst().shape()).getTextParagraphs()
                .getFirst().getTextRuns().getFirst();
        assertThat(run.isBold()).isTrue();
        assertThat(run.getXmlObject().toString()).contains("C00000");
    }

    @Test
    void shapeBindingColorsHidesResizesAndLinks() throws Exception {
        var slide = show.createSlide();
        XSLFAutoShape bar = TestDecks.name(slide.createAutoShape(), "bar");
        bar.setAnchor(new java.awt.Rectangle(10, 10, 200, 20));
        XSLFAutoShape light = TestDecks.name(slide.createAutoShape(), "ampel");
        light.setAnchor(new java.awt.Rectangle(10, 50, 20, 20));
        reload();
        QueryResult data = result(List.of("QUOTE", "STATUS", "URL"), new Object[] {new BigDecimal("0.25"), "red",
                "https://example.com"});
        apply(new ShapeBinder(), "bar", binding("bar", BindingType.SHAPE, null, null, null, "url",
                new SizeConfig("quote", null, null), null, false, null, null), data);
        apply(new ShapeBinder(), "ampel", binding("ampel", BindingType.SHAPE,
                List.of("status = 'red': fill=ci-red, line=000000", "status = 'green': hidden"), null, null, null,
                null, null, false, null, null), data);

        var index = ShapeIndex.of(reload());
        var barShape = (XSLFAutoShape) index.find("bar").getFirst().shape();
        assertThat(barShape.getAnchor().getWidth()).isEqualTo(50.0);
        assertThat(TextXml.cNvPr(barShape).isSetHlinkClick()).isTrue();
        assertValid(barShape.getXmlObject());
        var lightShape = (XSLFAutoShape) index.find("ampel").getFirst().shape();
        assertValid(lightShape.getXmlObject());
        assertThat(lightShape.getFillColor()).isEqualTo(new java.awt.Color(0xC0, 0, 0));
        assertThat(TextXml.cNvPr(lightShape).getHidden()).isFalse();
        assertThat(report.infos()).contains("1 Regel(n) angewendet", "Größe 25,00 % der Vorlage");
    }

    @Test
    void tableFooterSumsDynamicColumnsMergesAndRowRules() throws Exception {
        TestDecks.table(show.createSlide(), "tbl", new String[] {"Klasse", "Wert"},
                new String[] {"x", "1"}, new String[] {"Summe", "{wert}"});
        reload();
        QueryResult data = result(List.of("KLASSE", "FONDS", "WERT"),
                new Object[] {"Equities", "A", new BigDecimal("1.5")},
                new Object[] {"Equities", "B", new BigDecimal("2")},
                new Object[] {"Renten", "C", new BigDecimal("-1")});
        apply(new TableBinder(), "tbl", binding("tbl", BindingType.TABLE, List.of("wert < 0: italic, row"), null,
                null, null, null, null, true, List.of("klasse"), 1), data);

        var table = (XSLFTable) ShapeIndex.of(reload()).find("tbl").getFirst().shape();
        assertValid(table.getCTTable());
        var rows = TableXml.rows(table.getCTTable());
        assertThat(TableXml.columnCount(table.getCTTable())).isEqualTo(3);
        assertThat(rows).hasSize(5);
        assertThat(rows.getFirst().getTcList()).extracting(TableXml::cellText).containsExactly("KLASSE", "FONDS",
                "WERT");
        assertThat(TableXml.cellText(rows.get(4).getTcArray(1))).isEqualTo("2,50");
        assertThat(rows.get(1).getTcArray(0).getRowSpan()).isEqualTo(2);
        assertThat(rows.get(2).getTcArray(0).getVMerge()).isTrue();
        assertThat(rows.get(3).getTcArray(2).getTxBody().getPArray(0).getRArray(0).getRPr().getI()).isTrue();
        assertThat(rows.get(3).getTcArray(0).getTxBody().getPArray(0).getRArray(0).getRPr().getI()).isTrue();
    }
}
