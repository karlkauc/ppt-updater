package com.pptupdater.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.pptupdater.core.config.AxisConfig;
import com.pptupdater.core.config.AxisPadding;
import com.pptupdater.core.config.AxisScale;
import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.config.BindingType;
import com.pptupdater.core.config.DataLabels;
import com.pptupdater.core.config.PresentationConfig;
import com.pptupdater.core.config.SizeConfig;
import com.pptupdater.core.config.SlideMode;
import com.pptupdater.core.config.TextRows;
import com.pptupdater.core.config.TextTarget;
import com.pptupdater.core.workspace.Workspace;
import com.pptupdater.ui.PresentationModel.Binding;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.prefs.Preferences;
import javafx.scene.Node;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Spinner;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testfx.api.FxRobot;
import org.testfx.util.WaitForAsyncUtils;

/** Editorfelder für Folienmodus, Texte, Formen, Tabellen, Charts und das Dokument (Pakete G bis J). */
class BindingEditorFieldsTest {

    private static final Path EXAMPLES = Path.of(System.getProperty("examples.dir", "../examples"));

    @TempDir
    Path dir;

    private final Preferences prefs = UiTestSupport.freshPreferences();
    private final FxRobot robot = new FxRobot();
    private final TestDialogs dialogs = new TestDialogs();
    private Workspace workspace;

    @BeforeEach
    void setUp() throws Exception {
        workspace = DemoWorkspace.create(dir.resolve("Demo"));
        UiTestSupport.start(prefs, workspace.root(), path -> { }, dialogs, name -> null);
        robot.clickOn("#nav-presentations");
        WaitForAsyncUtils.waitForFxEvents();
    }

    @AfterEach
    void tearDown() throws Exception {
        UiTestSupport.stop(prefs);
    }

    @SuppressWarnings("unchecked")
    private TableView<Binding> bindings() {
        return robot.lookup("#bindingTable").queryAs(TableView.class);
    }

    private void tab(int index) {
        TabPane tabs = robot.lookup(".tab-pane").queryAs(TabPane.class);
        robot.interact(() -> tabs.getSelectionModel().select(index));
    }

    private void select(String shape) {
        robot.interact(() -> bindings().getSelectionModel().select(bindings().getItems().stream()
                .filter(b -> b.shape.equals(shape)).findFirst().orElseThrow()));
    }

    private Node node(String id) {
        return robot.lookup("#" + id).query();
    }

    private boolean shown(String id) {
        Node n = node(id);
        while (n != null) {
            if (!n.isVisible()) {
                return false;
            }
            n = n.getParent();
        }
        return true;
    }

    @SuppressWarnings("unchecked")
    private <T> void choose(String id, T value) {
        robot.interact(() -> ((ComboBox<T>) node(id)).setValue(value));
    }

    private void text(String id, String value) {
        robot.interact(() -> {
            if (node(id) instanceof TextArea a) {
                a.setText(value);
            } else if (node(id) instanceof SqlEditor e) {
                e.setText(value);
            } else if (node(id) instanceof ComboBox<?> c) {
                c.getEditor().setText(value);
            } else {
                ((TextField) node(id)).setText(value);
            }
        });
    }

    private PresentationConfig saved() throws Exception {
        robot.interact(() -> robot.lookup("#savePresentation").queryButton().fire());
        return workspace.loadPresentation("monatsreport-fonds").config();
    }

    private static BindingConfig binding(PresentationConfig config, String shape, BindingType type) {
        return config.bindings().stream().filter(b -> b.shape().equals(shape) && b.type() == type).findFirst()
                .orElseThrow();
    }

    @Test
    void showsExampleValuesAndOnlyTheFieldsOfTheType() {
        tab(1);
        select("chart_risiko");
        assertThat(robot.lookup("#binding-dataLabels").queryAs(ComboBox.class).getValue())
                .isEqualTo(DataLabels.PERCENT);
        assertThat(robot.lookup("#binding-numberFormat").queryAs(TextField.class).getText()).isEqualTo("0 %");
        assertThat(robot.lookup("#binding-altText").queryAs(TextField.class).getText())
                .isEqualTo("Risikoklassen per {stichtag}");
        assertThat(shown("binding-dataLabels")).isTrue();
        assertThat(shown("binding-sizeColumn")).isFalse();

        select("txt_positionen");
        assertThat(robot.lookup("#binding-textRows").queryAs(ComboBox.class).getValue())
                .isEqualTo(TextRows.PARAGRAPHS);
        assertThat(robot.lookup("#binding-links").queryAs(TextArea.class).getText()).isEqualTo("position = info_url");
        assertThat(shown("binding-textRows")).isTrue();
        assertThat(shown("binding-dataLabels")).isFalse();

        select("balken_quote");
        assertThat(robot.lookup("#binding-sizeColumn").queryAs(TextField.class).getText()).isEqualTo("invested");
        assertThat(robot.lookup("#binding-sizeMax").queryAs(TextField.class).getText()).isEqualTo("1");
        assertThat(shown("binding-sizeColumn")).isTrue();
        assertThat(shown("binding-rules")).isTrue();
        assertThat(shown("binding-textRows")).isFalse();
    }

    @Test
    void savesTextShapeTableAndChartOptions() throws Exception {
        tab(1);
        select("txt_positionen");
        choose("binding-textTarget", TextTarget.NOTES);
        text("binding-links", "position = info_url\nweight = info_url");
        select("ampel_status");
        text("binding-link", "info_url");
        select("balken_quote");
        text("binding-sizeMax", "100");
        choose("binding-sizeDirection", SizeConfig.Direction.HEIGHT);
        select("tbl_kennzahlen");
        robot.interact(() -> ((CheckBox) node("binding-dynamicColumns")).setSelected(true));
        text("binding-mergeColumns", "label");
        robot.interact(() -> ((Spinner<?>) node("binding-footerRows")).getValueFactory().increment(1));
        robot.interact(() -> ((Spinner<?>) node("binding-rowsPerSlide")).getValueFactory().increment(25));
        select("chart_performance");
        choose("binding-axisScale", AxisScale.FIXED);
        assertThat(shown("binding-axisMin")).isTrue();
        assertThat(shown("binding-axisPadding")).isFalse();
        text("binding-axisMin", "95");
        text("binding-axisMax", "110,5");
        text("binding-axisFormat", "0");
        choose("binding-dataLabels", DataLabels.NONE);
        text("binding-categoryGroup", "jahr");

        PresentationConfig config = saved();
        BindingConfig list = binding(config, "txt_positionen", BindingType.TEXT);
        assertThat(list.target()).isEqualTo(TextTarget.NOTES);
        assertThat(list.links()).containsExactly(Map.entry("position", "info_url"), Map.entry("weight", "info_url"));
        assertThat(binding(config, "ampel_status", BindingType.SHAPE).link()).isEqualTo("info_url");
        assertThat(binding(config, "balken_quote", BindingType.SHAPE).size())
                .isEqualTo(new SizeConfig("invested", 100.0, SizeConfig.Direction.HEIGHT));
        BindingConfig table = binding(config, "tbl_kennzahlen", BindingType.TABLE);
        assertThat(table.dynamicColumns()).isTrue();
        assertThat(table.mergeColumns()).containsExactly("label");
        assertThat(table.footerRows()).isEqualTo(1);
        assertThat(table.rowsPerSlide()).isEqualTo(25);
        BindingConfig chart = binding(config, "chart_performance", BindingType.CHART);
        assertThat(chart.axis()).isEqualTo(new AxisConfig(95.0, 110.5, null, "0"));
        assertThat(chart.dataLabels()).isEqualTo(DataLabels.NONE);
        assertThat(chart.mapping().categoryGroup()).isEqualTo("jahr");
    }

    @Test
    void axisScaleFromData() throws Exception {
        tab(1);
        select("chart_performance");
        // Das Beispiel skaliert die Performance aus den Daten
        assertThat(((ComboBox<?>) node("binding-axisScale")).getValue()).isEqualTo(AxisScale.DATA);
        assertThat(shown("binding-axisPadding")).isTrue();
        text("binding-axisMin", "0");
        text("binding-axisPadding", "5 %");
        choose("binding-axisPaddingOf", AxisPadding.VALUE);
        robot.interact(() -> ((CheckBox) node("binding-axisIncludeZero")).setSelected(true));
        assertThat(robot.lookup("#binding-axisHint").queryAs(javafx.scene.control.Label.class).getText())
                .contains("runde Werte");

        BindingConfig chart = binding(saved(), "chart_performance", BindingType.CHART);
        assertThat(chart.axis()).isEqualTo(new AxisConfig(AxisScale.DATA, 0.0, null, null, "0", 0.05,
                AxisPadding.VALUE, true));

        // Wechsel auf „PowerPoint automatisch“ verwirft Grenzen und Rand
        select("chart_performance");
        choose("binding-axisScale", AxisScale.AUTO);
        assertThat(shown("binding-axisMin")).isFalse();
        assertThat(binding(saved(), "chart_performance", BindingType.CHART).axis())
                .isEqualTo(new AxisConfig(AxisScale.AUTO, null, null, null, "0", null, null, false));
    }

    @Test
    void addsSlideBindingWithMode() throws Exception {
        tab(1);
        robot.interact(() -> robot.lookup("#addBinding").queryButton().fire());
        text("binding-shape", "chart_risiko");
        choose("binding-type", BindingType.SLIDE);
        assertThat(shown("binding-slideMode")).isTrue();
        choose("binding-slideMode", SlideMode.REPEAT);
        assertThat(robot.lookup("#slideModeHint").queryAs(javafx.scene.control.Label.class).getText())
                .contains("je Ergebniszeile");
        choose("binding-source", "risiko");
        text("binding-query", "SELECT DISTINCT fund_id FROM risk_allocation");

        BindingConfig slide = binding(saved(), "chart_risiko", BindingType.SLIDE);
        assertThat(slide.mode()).isEqualTo(SlideMode.REPEAT);
    }

    @Test
    @SuppressWarnings("unchecked")
    void savesOwnColorsOfThePresentation() throws Exception {
        tab(4);
        // Die Demo bringt eigene Farben „akzent“ und „hinweis“ mit (Zeilen 0 und 1)
        robot.interact(() -> robot.lookup("#pres-addColor").queryButton().fire());
        text("pres-color-name-2", "fonds-farbe");
        text("pres-color-hex-2", "112233");
        robot.interact(() -> robot.lookup("#pres-addSeriesColor").queryButton().fire());
        text("pres-series-key-2", "NAV");
        text("pres-series-color-2", "fonds-farbe");
        // Auswahl enthält eigene und zentrale Farben (farben.json der Demo)
        assertThat(((ComboBox<String>) node("pres-series-color-2")).getItems())
                .contains("fonds-farbe", "akzent", "ci-blau");
        // Vorschau zeigt die zentrale Palette, solange keine eigene da ist
        assertThat(robot.lookup("#pres-paletteStrip").queryAs(javafx.scene.layout.HBox.class).getChildren())
                .hasSize(5);

        var colors = saved().colors();
        assertThat(colors.colors()).containsExactly(Map.entry("akzent", "2E86AB"), Map.entry("hinweis", "E07A2E"),
                Map.entry("fonds-farbe", "112233"));
        assertThat(colors.series()).containsExactly(Map.entry("Fonds", "akzent"), Map.entry("Peergroup", "hinweis"),
                Map.entry("NAV", "fonds-farbe"));
        assertThat(colors.palette()).isEmpty();
    }

    @Test
    void savesDocumentPropertiesProtectionAndAppendedSlides() throws Exception {
        tab(0);
        assertThat(robot.lookup("#doc-title").queryAs(TextField.class).getText())
                .isEqualTo("Monatsreport {fundId} per {stichtag}");
        text("doc-status", "Entwurf");
        text("doc-custom", "Stichtag = {stichtag}\nAbteilung = Reporting");
        robot.interact(() -> ((CheckBox) node("doc-markFinal")).setSelected(true));
        text("doc-passwordEnv", "PPT_REPORT_PASSWORD");
        dialogs.fileAnswers.add(EXAMPLES.resolve("Monatsreport_Template.pptx"));
        robot.interact(() -> robot.lookup("#addAppend").queryButton().fire());
        // Zeile 0 ist der Disclaimer der Demo
        text("append-slides-1", "1-2");

        PresentationConfig config = saved();
        assertThat(config.properties().status()).isEqualTo("Entwurf");
        assertThat(config.properties().custom()).containsEntry("Abteilung", "Reporting");
        assertThat(config.markFinal()).isTrue();
        assertThat(config.protection().passwordEnv()).isEqualTo("PPT_REPORT_PASSWORD");
        assertThat(config.append()).hasSize(2).last().satisfies(a -> {
            assertThat(a.file()).endsWith("Monatsreport_Template.pptx");
            assertThat(a.slides()).isEqualTo("1-2");
        });

        robot.interact(() -> robot.lookup("#append-remove-1").queryButton().fire());
        assertThat(saved().append()).extracting(com.pptupdater.core.config.AppendConfig::file)
                .containsExactly("../vorlagen/Disclaimer.pptx");
    }
}
