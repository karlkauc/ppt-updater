package com.pptupdater.core.docx;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pptupdater.core.binding.BindingData;
import com.pptupdater.core.binding.BindingException;
import com.pptupdater.core.binding.BindingReport;
import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.config.BindingType;
import com.pptupdater.core.data.QueryResult;
import com.pptupdater.core.format.ValueFormatter;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.junit.jupiter.api.Test;

/** Word-Binder einzeln: Platzhalter über Run-Grenzen, Textmarken, Steuerelemente, Tabellen, Fehler vor Änderung. */
class DocxBindersTest {

    private final BindingReport report = new BindingReport();

    /**
     * Dokument mit einem über drei Runs verteilten Platzhalter, einer leeren Textmarke {@code bm}, einem
     * Inhaltssteuerelement {@code ctl} im Platzhalterzustand und der Tabelle {@code tbl} (Kopf + 3 Datenzeilen).
     */
    private static XWPFDocument document() {
        XWPFDocument doc = new XWPFDocument();
        XWPFParagraph p = doc.createParagraph();
        p.createRun().setText("Stand {asOf");
        p.createRun().setText("Date");
        var bold = p.createRun();
        bold.setBold(true);
        bold.setText("} – Ende");

        XWPFParagraph q = doc.createParagraph();
        var italic = q.createRun();
        italic.setItalic(true);
        italic.setText("Währung: ");
        q.getCTP().addNewBookmarkStart().setName("bm");
        q.getCTP().getBookmarkStartArray(0).setId(BigInteger.ONE);
        q.getCTP().addNewBookmarkEnd().setId(BigInteger.ONE);

        var sdt = doc.getDocument().getBody().addNewSdt();
        sdt.addNewSdtPr().addNewTag().setVal("ctl");
        sdt.getSdtPr().addNewShowingPlcHdr();
        var r = sdt.addNewSdtContent().addNewP().addNewR();
        r.addNewRPr().addNewRStyle().setVal("PlaceholderText");
        r.addNewT().setStringValue("Klicken Sie hier, um Text einzugeben.");

        XWPFTable table = doc.createTable(4, 2);
        table.getCTTbl().getTblPr().addNewTblCaption().setVal("tbl");
        table.getRow(0).getCell(0).setText("Name");
        table.getRow(0).getCell(1).setText("Wert");
        for (int i = 1; i <= 3; i++) {
            table.getRow(i).getCell(0).setText("x" + i);
        }
        return doc;
    }

    private static BindingConfig binding(String shape, BindingType type) {
        return new BindingConfig(shape, type, "db", "SELECT ...", null, null, null, false);
    }

    /** Text nach Schreiben und erneutem Einlesen (POI hält Runs und Zeilen sonst zwischengespeichert). */
    private static String text(XWPFDocument doc) throws Exception {
        try (var reread = reread(doc); var extractor = new XWPFWordExtractor(reread)) {
            return extractor.getText();
        }
    }

    private static XWPFDocument reread(XWPFDocument doc) throws Exception {
        var out = new java.io.ByteArrayOutputStream();
        doc.write(out);
        return new XWPFDocument(new java.io.ByteArrayInputStream(out.toByteArray()));
    }

    @Test
    void replacesPlaceholderSplitAcrossRunsKeepingFirstRunFormat() throws Exception {
        try (XWPFDocument doc = document()) {
            var result = new QueryResult(List.of("ASOFDATE"), List.<List<Object>>of(List.of("31.10.2026")));
            new DocxTextBinder().apply(DocxIndex.of(doc).find(DocxIndex.DOCUMENT),
                    binding(DocxIndex.DOCUMENT, BindingType.TEXT), new BindingData(Map.of(), result),
                    new ValueFormatter(), report);
            try (XWPFDocument reread = reread(doc)) {
                XWPFParagraph p = reread.getParagraphs().getFirst();
                assertThat(p.getText()).isEqualTo("Stand 31.10.2026 – Ende");
                assertThat(p.getRuns().getFirst().text()).isEqualTo("Stand 31.10.2026");
                assertThat(p.getRuns().get(2).isBold()).isTrue();
            }
            // Steuerelement mit Tag gehört seinem eigenen Binding
            assertThat(doc.getDocument().getBody().getSdtArray(0).xmlText()).contains("Klicken Sie hier");
        }
    }

    @Test
    void fillsEmptyBookmarkWithFormatOfPrecedingRun() throws Exception {
        try (XWPFDocument doc = document()) {
            var result = new QueryResult(List.of("CURRENCY"), List.<List<Object>>of(List.of("EUR")));
            new DocxTextBinder().apply(DocxIndex.of(doc).find("bm"), binding("bm", BindingType.TEXT),
                    new BindingData(Map.of(), result), new ValueFormatter(), report);
            assertThat(text(doc)).contains("Währung: EUR");
            var runs = doc.getDocument().getBody().getPArray(1).getRList();
            assertThat(runs).hasSize(2);
            assertThat(runs.get(1).getRPr().sizeOfIArray()).isEqualTo(1);
        }
    }

    @Test
    void contentControlGetsValueAndLeavesPlaceholderState() throws Exception {
        try (XWPFDocument doc = document()) {
            var result = new QueryResult(List.of("TEXT"), List.<List<Object>>of(List.of("Zeile 1\nZeile 2")));
            new DocxTextBinder().apply(DocxIndex.of(doc).find("ctl"), binding("ctl", BindingType.TEXT),
                    new BindingData(Map.of(), result), new ValueFormatter(), report);
            var sdt = doc.getDocument().getBody().getSdtArray(0);
            assertThat(sdt.getSdtPr().xmlText()).doesNotContain("showingPlcHdr");
            assertThat(sdt.getSdtContent().xmlText()).doesNotContain("PlaceholderText").contains("br/>")
                    .contains("Zeile 1").contains("Zeile 2");
        }
    }

    @Test
    void tableShrinksAndGrows() throws Exception {
        try (XWPFDocument doc = document()) {
            List<List<Object>> rows = new ArrayList<>();
            rows.add(Arrays.asList("a", new BigDecimal("1.5")));
            new DocxTableBinder().apply(DocxIndex.of(doc).find("tbl"), binding("tbl", BindingType.TABLE),
                    new BindingData(Map.of(), new QueryResult(List.of("NAME", "WERT"), rows)), new ValueFormatter(),
                    report);
            var table = doc.getDocument().getBody().getTblArray(0);
            assertThat(table.sizeOfTrArray()).isEqualTo(2);

            for (int i = 0; i < 4; i++) {
                rows.add(Arrays.asList("b" + i, BigDecimal.ONE));
            }
            new DocxTableBinder().apply(DocxIndex.of(doc).find("tbl"), binding("tbl", BindingType.TABLE),
                    new BindingData(Map.of(), new QueryResult(List.of("NAME", "WERT"), rows)), new ValueFormatter(),
                    report);
            assertThat(table.sizeOfTrArray()).isEqualTo(6);
            assertThat(text(doc)).contains("a\t1,50", "b3\t1");
        }
    }

    @Test
    void wrongTargetFailsBeforeAnyChange() throws Exception {
        try (XWPFDocument doc = document()) {
            String before = doc.getDocument().xmlText();
            assertThatThrownBy(() -> new DocxTableBinder().apply(DocxIndex.of(doc).find("bm"),
                    binding("bm", BindingType.TABLE), new BindingData(Map.of(),
                            new QueryResult(List.of("A"), List.<List<Object>>of(List.of("x")))),
                    new ValueFormatter(), report))
                    .isInstanceOf(BindingException.class).hasMessageContaining("keine Tabelle");
            assertThatThrownBy(() -> new DocxChartBinder().apply(DocxIndex.of(doc).find("tbl"),
                    binding("tbl", BindingType.CHART), new BindingData(Map.of(),
                            new QueryResult(List.of("A"), List.<List<Object>>of(List.of("x")))),
                    new ValueFormatter(), report))
                    .isInstanceOf(BindingException.class).hasMessageContaining("kein Chart");
            assertThat(doc.getDocument().xmlText()).isEqualTo(before);
        }
    }
}
