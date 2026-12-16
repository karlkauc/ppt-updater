package com.pptupdater.core.binding;

import static com.pptupdater.core.testsupport.TestDecks.table;
import static com.pptupdater.core.testsupport.TestDecks.textBox;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.config.BindingType;
import com.pptupdater.core.data.QueryResult;
import com.pptupdater.core.format.ValueFormatter;
import com.pptupdater.core.pptx.ShapeIndex;
import com.pptupdater.core.pptx.TableXml;
import com.pptupdater.core.testsupport.TestDecks;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFTable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.openxmlformats.schemas.drawingml.x2006.main.CTTableRow;

class TableBinderTest {

    private static final String[] HEADER = {"Kennzahl", "Monat", "YTD"};

    private final XMLSlideShow show = new XMLSlideShow();
    private final BindingReport report = new BindingReport();

    @AfterEach
    void close() throws Exception {
        show.close();
    }

    private static BindingConfig binding(List<String> columns, Integer headerRows) {
        return new BindingConfig("tbl", BindingType.TABLE, "db", "SELECT ...", null, columns, headerRows, false);
    }

    private void apply(BindingConfig binding, QueryResult result) throws BindingException {
        new TableBinder().apply(ShapeIndex.of(show).find("tbl"), binding, new BindingData(Map.of(), result),
                new ValueFormatter(), report);
    }

    private static QueryResult kpis(int rows) {
        List<List<Object>> data = new ArrayList<>();
        for (int i = 1; i <= rows; i++) {
            data.add(Arrays.asList("Kennzahl " + i, new BigDecimal(i + "000.5"), new BigDecimal("0.0" + i)));
        }
        return new QueryResult(List.of("LABEL", "VALUE_MONTH", "VALUE_YTD"), data);
    }

    /** Zellentexte aller Zeilen nach dem Schreiben und erneuten Einlesen. */
    private List<List<String>> texts() throws Exception {
        try (var reread = TestDecks.roundTrip(show)) {
            var table = (XSLFTable) ShapeIndex.of(reread).find("tbl").getFirst().shape();
            return TableXml.rows(TableXml.table(table)).stream()
                    .map(r -> r.getTcList().stream().map(TableXml::cellText).toList())
                    .toList();
        }
    }

    private XSLFTable template(int dataRows) {
        String[][] rows = new String[dataRows][];
        for (int i = 0; i < dataRows; i++) {
            rows[i] = new String[] {"x", "x", "x"};
        }
        return table(show.createSlide(), "tbl", HEADER, rows);
    }

    @Test
    void appliesConditionalFormattingPerCell() throws Exception {
        template(1);
        var rules = new BindingConfig("tbl", BindingType.TABLE, "db", "SELECT ...", null,
                List.of("label", "value_month", "value_ytd"), null, false,
                List.of("value_month < 0: color=C00000", "label = 'Kennzahl 2': fill=FFC7CE, bold"));
        var result = new QueryResult(List.of("LABEL", "VALUE_MONTH", "VALUE_YTD"), List.of(
                Arrays.asList("Kennzahl 1", new BigDecimal("-1.5"), BigDecimal.ONE),
                Arrays.asList("Kennzahl 2", new BigDecimal("2"), BigDecimal.ONE)));
        apply(rules, result);

        try (var reread = TestDecks.roundTrip(show)) {
            var table = (XSLFTable) ShapeIndex.of(reread).find("tbl").getFirst().shape();
            var rows = TableXml.rows(TableXml.table(table));
            var negative = rows.get(1).getTcArray(1).getTxBody().getPArray(0).getRArray(0).getRPr();
            assertThat(negative.getSolidFill().getSrgbClr().getVal()).containsExactly(0xC0, 0x00, 0x00);
            assertThat(rows.get(1).getTcArray(0).isSetTcPr() && rows.get(1).getTcArray(0).getTcPr().isSetSolidFill())
                    .isFalse();
            var marked = rows.get(2).getTcArray(0);
            assertThat(marked.getTcPr().getSolidFill().getSrgbClr().getVal()).containsExactly(0xFF, 0xC7, 0xCE);
            assertThat(marked.getTxBody().getPArray(0).getRArray(0).getRPr().getB()).isTrue();
            var positive = rows.get(2).getTcArray(1).getTxBody().getPArray(0).getRArray(0).getRPr();
            assertThat(positive.isSetSolidFill()).isFalse();
        }
        assertThat(report.infos()).contains("2 Zellen bedingt formatiert");
    }

    @Test
    void ruleOnHiddenColumnFailsBeforeChanging() {
        template(1);
        var rules = new BindingConfig("tbl", BindingType.TABLE, "db", "SELECT ...", null,
                List.of("label"), null, false, List.of("value_month < 0: color=C00000"));
        assertThatThrownBy(() -> apply(rules, kpis(1)))
                .isInstanceOf(BindingException.class)
                .hasMessage("Regel 'value_month < 0: color=C00000': Spalte 'value_month' wird in der Tabelle"
                        + " nicht angezeigt");
    }

    @Test
    void rowRuleMayUseColumnThatIsNotShown() throws Exception {
        template(2);
        var rules = new BindingConfig("tbl", BindingType.TABLE, "db", "SELECT ...", null,
                List.of("label", "value_month"), null, false, List.of("value_ytd = 0: bold, row"));
        var result = new QueryResult(List.of("LABEL", "VALUE_MONTH", "VALUE_YTD"), List.of(
                Arrays.asList("Summe", BigDecimal.TEN, BigDecimal.ZERO),
                Arrays.asList("Teil", BigDecimal.ONE, BigDecimal.ONE)));
        apply(rules, result);
        try (var reread = TestDecks.roundTrip(show)) {
            var table = (XSLFTable) ShapeIndex.of(reread).find("tbl").getFirst().shape();
            var rows = TableXml.rows(TableXml.table(table));
            assertThat(rows.get(1).getTcArray(1).getTxBody().getPArray(0).getRArray(0).getRPr().getB()).isTrue();
            var plain = rows.get(2).getTcArray(0).getTxBody().getPArray(0).getRArray(0);
            assertThat(plain.isSetRPr() && plain.getRPr().getB()).isFalse();
        }
    }

    @Test
    void fillsMatchingRowsWithoutWarnings() throws Exception {
        template(2);
        apply(binding(List.of(), null), kpis(2));

        assertThat(texts()).containsExactly(
                List.of("Kennzahl", "Monat", "YTD"),
                List.of("Kennzahl 1", "1.000,50", "0,01"),
                List.of("Kennzahl 2", "2.000,50", "0,02"));
        assertThat(report.warnings()).isEmpty();
        assertThat(report.infos()).containsExactly("2 Zeilen, 3 Spalten geschrieben");
    }

    @Test
    void addsRowsByCopyingLastDataRowWithFormat() throws Exception {
        XSLFTable table = template(1);

        apply(binding(List.of(), null), kpis(3));

        assertThat(texts()).hasSize(4).last().isEqualTo(List.of("Kennzahl 3", "3.000,50", "0,03"));
        assertThat(report.warnings()).containsExactly("Vorlage hat 1 Datenzeile(n), Abfrage lieferte 3;"
                + " 2 Zeile(n) ergänzt");

        List<CTTableRow> rows = TableXml.rows(TableXml.table(table));
        var addedRun = rows.get(3).getTcArray(1).getTxBody().getPArray(0).getRArray(0);
        assertThat(addedRun.getRPr().getSz()).isEqualTo(1100);
        assertThat(rows.get(0).getTcArray(0).getTxBody().getPArray(0).getRArray(0).getRPr().getB()).isTrue();
        // Rahmen wächst auf 4 Zeilen à 20 pt
        assertThat(frameHeight(table)).isEqualTo(org.apache.poi.util.Units.toEMU(4 * 20));
    }

    @Test
    void removesSurplusRows() throws Exception {
        template(4);
        apply(binding(List.of(), null), kpis(2));

        assertThat(texts()).hasSize(3);
        assertThat(report.warnings()).containsExactly("Vorlage hat 4 Datenzeile(n), Abfrage lieferte 2;"
                + " 2 Zeile(n) entfernt");
    }

    @Test
    void emptyResultRemovesAllDataRowsAndKeepsHeader() throws Exception {
        template(2);
        apply(binding(List.of(), null), kpis(0));

        assertThat(texts()).containsExactly(List.of("Kennzahl", "Monat", "YTD"));
        assertThat(report.warnings()).containsExactly("Abfrage lieferte keine Zeilen; alle Datenzeilen entfernt");
    }

    @Test
    void selectsColumnsInOrderWithFormats() throws Exception {
        template(1);
        apply(binding(List.of("label", "value_ytd:#,##0.0 %", "value_month:#,##0"), null), kpis(1));

        assertThat(texts().get(1)).containsExactly("Kennzahl 1", "1,0 %", "1.001");
    }

    @Test
    void writesNullAsEmptyCell() throws Exception {
        template(1);
        apply(binding(List.of(), null), new QueryResult(List.of("A", "B", "C"),
                List.of(Arrays.asList("a", null, 3))));
        assertThat(texts().get(1)).containsExactly("a", "", "3");
    }

    @Test
    void warnsAboutColumnCountMismatch() throws Exception {
        template(1);
        apply(binding(List.of("label", "value_month"), null), kpis(1));

        assertThat(texts().get(1)).containsExactly("Kennzahl 1", "1.000,50", "");
        assertThat(report.warnings()).containsExactly(
                "Abfrage liefert 2 Spalten, Tabelle hat 3; restliche Zellen bleiben leer");
    }

    @Test
    void warnsAboutSurplusColumns() throws Exception {
        template(1);
        apply(binding(List.of(), null), new QueryResult(List.of("A", "B", "C", "D"),
                List.of(List.of("a", "b", "c", "d"))));
        assertThat(texts().get(1)).containsExactly("a", "b", "c");
        assertThat(report.warnings()).containsExactly(
                "Abfrage liefert 4 Spalten, Tabelle hat 3; überzählige Spalten werden nicht geschrieben");
    }

    @Test
    void supportsSeveralHeaderRowsAndNoHeader() throws Exception {
        template(2);
        apply(binding(List.of(), 2), kpis(1));
        assertThat(texts()).extracting(r -> r.getFirst()).containsExactly("Kennzahl", "x", "Kennzahl 1");

        show.removeSlide(0);
        template(1);
        apply(binding(List.of(), 0), kpis(2));
        assertThat(texts()).extracting(r -> r.getFirst()).containsExactly("Kennzahl 1", "Kennzahl 2");
    }

    @Test
    void missingColumnFailsWithoutChanges() throws Exception {
        template(1);
        assertThatThrownBy(() -> apply(binding(List.of("label", "gibt_es_nicht"), null), kpis(3)))
                .isInstanceOf(BindingException.class)
                .hasMessage("Spalte(n) [gibt_es_nicht] fehlen im Abfrageergebnis;"
                        + " vorhanden: [LABEL, VALUE_MONTH, VALUE_YTD]");
        assertThat(texts()).hasSize(2).last().isEqualTo(List.of("x", "x", "x"));
    }

    @Test
    void invalidColumnFormatFailsWithoutChanges() throws Exception {
        template(1);
        assertThatThrownBy(() -> apply(binding(List.of("label", "value_month:0.0.0"), null), kpis(3)))
                .isInstanceOf(BindingException.class)
                .hasMessage("Spalte 'VALUE_MONTH': Ungültiges Zahlenformat '0.0.0'");
        assertThat(texts()).hasSize(2);
    }

    @Test
    void templateNeedsDataRowBelowHeader() {
        template(0);
        assertThatThrownBy(() -> apply(binding(List.of(), null), kpis(1)))
                .isInstanceOf(BindingException.class)
                .hasMessageContaining("mindestens eine Datenzeile als Formatvorlage");
    }

    @Test
    void rejectsNonTableShape() {
        textBox(show.createSlide(), "tbl", "Text");
        assertThatThrownBy(() -> apply(binding(List.of(), null), kpis(1)))
                .isInstanceOf(BindingException.class)
                .hasMessage("Shape auf Folie 1 ist keine Tabelle, sondern Text");
    }

    private static long frameHeight(XSLFTable table) {
        return ((org.openxmlformats.schemas.presentationml.x2006.main.CTGraphicalObjectFrame) table.getXmlObject())
                .getXfrm().getExt().getCy();
    }
}
