package com.pptupdater.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.pptupdater.core.config.BindingType;
import com.pptupdater.core.pptx.TemplateShapes.ShapeInfo;
import com.pptupdater.core.workspace.Workspace;
import com.pptupdater.ui.PresentationModel.Binding;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.prefs.Preferences;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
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

/** Seite „Präsentationen“ gegen das Demo-Arbeitsverzeichnis. */
class PresentationsViewTest {

    private static final Path EXAMPLES = Path.of(System.getProperty("examples.dir", "../examples"));
    /** Bindings und Folien der Demo-Präsentation (examples/monatsreport.json, Vorlage mit 19 Folien). */
    private static final int DEMO_BINDINGS = demoBindings();
    private static final String FIRST_SLIDE = "Folie 1 von 19";
    private static final String RESULT_FIRST_SLIDE = "Folie 1 von 26";

    private static int demoBindings() {
        try {
            return new com.pptupdater.core.config.ConfigLoader().loadPresentation(EXAMPLES.resolve("monatsreport.json"))
                    .config().bindings().size();
        } catch (com.pptupdater.core.config.ConfigException e) {
            throw new IllegalStateException(e);
        }
    }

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

    @SuppressWarnings("unchecked")
    private TableView<ShapeInfo> shapes() {
        return robot.lookup("#shapeTable").queryAs(TableView.class);
    }

    private void tab(int index) {
        TabPane tabs = robot.lookup(".tab-pane").queryAs(TabPane.class);
        robot.interact(() -> tabs.getSelectionModel().select(index));
    }

    private void selectBinding(String shape) {
        robot.interact(() -> bindings().getSelectionModel().select(bindings().getItems().stream()
                .filter(b -> b.shape.equals(shape)).findFirst().orElseThrow()));
    }

    private void set(String id, String text) {
        var node = robot.lookup("#" + id).query();
        robot.interact(() -> {
            if (node instanceof ColumnListEditor list) {
                list.edit(text.isEmpty() ? List.of() : List.of(text.split("\n")));
            } else if (node instanceof TextArea a) {
                a.setText(text);
            } else if (node instanceof SqlEditor e) {
                e.setText(text);
            } else if (node instanceof ComboBox<?> c) {
                c.getEditor().setText(text);
            } else {
                ((TextField) node).setText(text);
            }
        });
    }

    /** Binding-Editor so scrollen, dass {@code node} mit {@code margin} Abstand oben sichtbar ist (Screenshots). */
    private void scrollTo(javafx.scene.Node node, double margin) {
        var scroll = robot.lookup("#bindingScroll").queryAs(javafx.scene.control.ScrollPane.class);
        robot.interact(() -> {
            var content = scroll.getContent();
            var bounds = content.sceneToLocal(node.localToScene(node.getBoundsInLocal()));
            double range = content.getBoundsInLocal().getHeight() - scroll.getViewportBounds().getHeight();
            scroll.setVvalue(Math.max(0, Math.min(1, (bounds.getMinY() - margin) / range)));
        });
        WaitForAsyncUtils.waitForFxEvents();
    }

    /** Knopf auslösen, auch wenn er außerhalb des sichtbaren Ausschnitts liegt (Scrollbereich). */
    private void fire(String id) {
        var button = robot.lookup("#" + id).queryButton();
        robot.interact(button::fire);
    }

    private String banner() {
        return robot.lookup("#presentationBanner").queryAs(Label.class).getText();
    }

    @Test
    void showsDemoPresentationWithBindingsAndShapes() throws Exception {
        assertThat(robot.lookup("#editorTitle").queryAs(Label.class).getText()).isEqualTo("Monatsreport Fonds");
        assertThat(robot.lookup("#pres-output").queryAs(TextField.class).getText())
                .isEqualTo("Monatsreport_{fundId}_{stichtag}.pptx");
        assertThat(robot.lookup("#pres-template").queryAs(Label.class).getText())
                .isEqualTo("Monatsreport_Template.pptx");
        UiTestSupport.screenshot("presentations-general");

        tab(1);
        assertThat(bindings().getItems()).extracting(b -> b.shape).startsWith("txt_stichtag", "txt_fondsname",
                "txt_fusszeile", "tbl_kennzahlen", "chart_performance", "chart_risiko", "txt_positionen", "ampel_status", "balken_quote",
                "txt_quote", "txt_kommentar").contains("chart_kurs", "tbl_positionen", "img_logo")
                .hasSize(DEMO_BINDINGS);
        selectBinding("tbl_kennzahlen");
        assertThat(robot.lookup("#binding-columns").queryAs(ColumnListEditor.class).value())
                .containsExactly("label", "value_month:#,##0.00 %", "value_ytd:#,##0.00 %");
        assertThat(robot.lookup("#binding-columns-format-1").queryAs(ComboBox.class).getEditor().getText())
                .isEqualTo("#,##0.00 %");
        // Tabellenfelder sichtbar, Chartfelder ausgeblendet (Sichtbarkeit hängt am umgebenden Bereich)
        assertThat(robot.lookup("#binding-columns").query().getParent().isVisible()).isTrue();
        assertThat(robot.lookup("#binding-category").query().getParent().getParent().isVisible()).isFalse();

        tab(2);
        assertThat(shapes().getItems()).extracting(ShapeInfo::name).contains("txt_hinweis", "chart_risiko");
        UiTestSupport.screenshot("presentations-shapes");
    }

    @Test
    void testsQueryWithPreview() throws Exception {
        tab(1);
        selectBinding("chart_performance");
        set("test-stichtag", "31.10.2026");
        set("test-fundId", "F001");
        fire("testQuery");
        WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS,
                () -> robot.lookup("#previewInfo").queryAs(Label.class).getText().contains("Zeilen"));

        assertThat(robot.lookup("#previewInfo").queryAs(Label.class).getText())
                .startsWith("Mehr als 50 Zeilen (die ersten 50 angezeigt) · ");
        @SuppressWarnings("unchecked")
        TableView<List<Object>> preview = robot.lookup("#queryPreview").queryAs(TableView.class);
        assertThat(preview.getColumns()).extracting(c -> c.getText()).containsExactly("NAV_DATE", "NAV", "BENCHMARK");
        assertThat(preview.getItems()).hasSize(50);
        // für den Screenshot zur Datenvorschau scrollen
        var scroll = robot.lookup("#bindingScroll").queryAs(javafx.scene.control.ScrollPane.class);
        robot.interact(() -> scroll.setVvalue(1));
        UiTestSupport.screenshot("presentations-bindings");
        robot.interact(() -> scroll.setVvalue(0));

        set("binding-series", "nav\nbenchmark\ngibt_es_nicht");
        fire("testQuery");
        WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS,
                () -> robot.lookup("#previewInfo").queryAs(Label.class).getText().contains("fehlen"));
        assertThat(robot.lookup("#previewInfo").queryAs(Label.class).getText())
                .endsWith("Spalten fehlen im Ergebnis: gibt_es_nicht");
    }

    @Test
    void columnListWithFormatsExamplesAndOrder() throws Exception {
        tab(1);
        selectBinding("tbl_kennzahlen");
        set("test-stichtag", "31.10.2026");
        set("test-fundId", "F001");
        fire("testQuery");
        WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS,
                () -> robot.lookup("#previewInfo").queryAs(Label.class).getText().contains("Zeilen"));
        ColumnListEditor columns = robot.lookup("#binding-columns").queryAs(ColumnListEditor.class);
        // Beispielwert der ersten Zeile im Format der Spalte
        assertThat(robot.lookup("#binding-columns-example-0").queryAs(Label.class).getText()).startsWith("= ");
        @SuppressWarnings("unchecked")
        ComboBox<ColumnListEditor.Preset> format = robot.lookup("#binding-columns-format-2").queryAs(ComboBox.class);
        robot.interact(() -> format.setValue(format.getItems().stream().filter(p -> p.pattern().equals("0.0%"))
                .findFirst().orElseThrow()));
        robot.interact(() -> ((javafx.scene.control.CheckBox) robot.lookup("#binding-columns-dash-2").query())
                .setSelected(true));
        assertThat(robot.lookup("#binding-columns-example-2").queryAs(Label.class).getText()).endsWith("%");
        // unbekannte Spalte wird markiert
        set("binding-columns", "label\nvalue_month:#,##0.00 %\nvalue_ytd:0.0%|-\ngibt_es_nicht");
        assertThat(robot.lookup("#binding-columns-name-3").query().getPseudoClassStates())
                .anyMatch(pc -> pc.getPseudoClassName().equals("danger"));
        robot.interact(() -> robot.lookup("#binding-columns-remove-3").queryButton().fire());
        robot.interact(() -> robot.lookup("#binding-columns-up-2").queryButton().fire());
        assertThat(columns.value()).containsExactly("label", "value_ytd:0.0%|-", "value_month:#,##0.00 %");
        scrollTo(columns, 120);
        UiTestSupport.screenshot("presentations-columns");
        robot.clickOn("#savePresentation");
        assertThat(workspace.loadPresentation("monatsreport-fonds").config().bindings().get(3).columns())
                .containsExactly("label", "value_ytd:0.0%|-", "value_month:#,##0.00 %");
    }

    @Test
    void editsAndSavesBinding() throws Exception {
        tab(1);
        selectBinding("tbl_kennzahlen");
        set("binding-columns", "label\nvalue_ytd:#,##0.0 %");
        robot.clickOn("#savePresentation");

        assertThat(UiTestSupport.toasts(robot)).anyMatch(t -> t.startsWith("Gespeichert. Die Präsentation ist bereit"));
        var saved = workspace.loadPresentation("monatsreport-fonds").config().bindings().get(3);
        assertThat(saved.columns()).containsExactly("label", "value_ytd:#,##0.0 %");
        assertThat(saved.headerRows()).isEqualTo(1);
        assertThat(saved.rules()).as("Formatregeln aus dem Beispiel bleiben erhalten")
                .containsExactly("value_month < 0: color=C00000", "value_ytd < 0: color=C00000");
    }

    @Test
    void saveKeepsSelectedBindingAndFocusInQuery() throws Exception {
        tab(1);
        selectBinding("tbl_kennzahlen");
        SqlEditor q = robot.lookup("#binding-query").queryAs(SqlEditor.class);
        robot.interact(q::requestFocus);
        set("binding-query", "SELECT 1 AS eins");
        robot.interact(() -> q.area().moveTo(7));
        robot.clickOn("#savePresentation");
        WaitForAsyncUtils.waitForFxEvents();

        assertThat(workspace.loadPresentation("monatsreport-fonds").config().bindings().get(3).query())
                .isEqualTo("SELECT 1 AS eins");
        assertThat(bindings().getSelectionModel().getSelectedItem().shape).isEqualTo("tbl_kennzahlen");
        assertThat(q.getScene().getFocusOwner()).as("Fokus wieder im SQL-Feld").isSameAs(q.area());
        assertThat(q.getCaretPosition()).isEqualTo(7);
    }

    @Test
    void saveKeepsBindingFilter() throws Exception {
        tab(1);
        set("bindingFilter", "kennzahlen");
        selectBinding("tbl_kennzahlen");
        set("binding-columns", "label\nvalue_ytd:#,##0.0 %");
        fire("savePresentation");
        WaitForAsyncUtils.waitForFxEvents();

        assertThat(robot.lookup("#bindingFilter").queryAs(TextField.class).getText()).isEqualTo("kennzahlen");
        assertThat(bindings().getSelectionModel().getSelectedItem().shape).isEqualTo("tbl_kennzahlen");
    }

    @Test
    void slidePreviewWithDataShowsResultOfDryRun() throws Exception {
        tab(1);
        selectBinding("tbl_kennzahlen");
        set("test-stichtag", "31.10.2026");
        set("test-fundId", "F001");
        tab(3);
        WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS, () -> previewLabel().equals(FIRST_SLIDE));
        robot.interact(() -> robot.lookup("#previewWithData").queryAs(javafx.scene.control.ToggleButton.class)
                .setSelected(true));
        Label info = robot.lookup("#previewDataInfo").queryAs(Label.class);
        WaitForAsyncUtils.waitFor(60, TimeUnit.SECONDS, () -> info.getText().startsWith("Mit Daten"));
        // Ergebnis hat mehr Folien als die Vorlage (Folgefolie, Folie je Anteilsklasse, Anhang)
        WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS, () -> previewLabel().equals(RESULT_FIRST_SLIDE));
        assertThat(info.getText()).isEqualTo("Mit Daten: stichtag = 31.10.2026, fundId = F001 · Warnung");
        assertThat(java.nio.file.Files.list(workspace.outputDir()).toList()).as("nichts im Ausgabeordner").isEmpty();
        robot.interact(() -> robot.lookup("#previewNext").queryButton().fire());
        WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS, () -> previewLabel().equals("Folie 2 von 26"));
        WaitForAsyncUtils.waitForFxEvents();
        UiTestSupport.screenshot("presentations-preview-data");
    }

    /** Excel- und Word-Vorlagen: vereinfachte Vorschau je Blatt bzw. Seite, Ziele anklickbar, nicht umbenennbar. */
    @Test
    void previewOfExcelAndWordTemplates() throws Exception {
        @SuppressWarnings("unchecked")
        ListView<com.pptupdater.core.workspace.PresentationEntry> list =
                robot.lookup("#presentationEditorList").queryAs(ListView.class);
        String[][] cases = {
            {"(Excel)", "Blatt Bericht (1 von 3)", "tbl_kennzahlen", "Tabelle", "Blatt Positionen (2 von 3)",
                "presentations-preview-excel"},
            {"(Word)", "Seite 1 von 2", "ctl_kommentar", "Text", "Seite 2 von 2", "presentations-preview-word"}};
        for (String[] c : cases) {
            robot.interact(() -> list.getSelectionModel().select(list.getItems().stream()
                    .filter(e -> e.displayName().endsWith(c[0])).findFirst().orElseThrow()));
            tab(3);
            WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS, () -> previewLabel().equals(c[1]));
            WaitForAsyncUtils.waitForFxEvents();
            robot.interact(() -> robot.lookup("#box-" + c[2]).query().getOnMouseClicked().handle(null));
            UiTestSupport.screenshot(c[5]);
            assertThat(robot.lookup("#previewShapeInfo").queryAs(Label.class).getText())
                    .startsWith(c[2] + " · " + c[3] + " · gebunden als");
            assertThat(robot.lookup("#previewRename").query().isVisible()).isFalse();
            robot.interact(() -> robot.lookup("#previewNext").queryButton().fire());
            WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS, () -> previewLabel().equals(c[4]));
            tab(0);
        }
    }

    @Test
    void sqlFieldHighlightsAndCtrlEnterTestsWithoutNewLine() throws Exception {
        tab(1);
        selectBinding("chart_performance");
        set("test-stichtag", "31.10.2026");
        set("test-fundId", "F001");
        SqlEditor q = robot.lookup("#binding-query").queryAs(SqlEditor.class);
        String before = q.getText();
        assertThat(q.area().getStyleSpans(0, before.length()).styleStream().flatMap(java.util.Collection::stream))
                .contains("sql-keyword", "sql-param");
        robot.interact(q::requestFocus);
        robot.push(javafx.scene.input.KeyCode.SHORTCUT, javafx.scene.input.KeyCode.ENTER);
        WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS,
                () -> robot.lookup("#previewInfo").queryAs(Label.class).getText().contains("Zeilen"));
        assertThat(q.getText()).isEqualTo(before);
    }

    @Test
    void offersColumnsOfTestedQueryAndTablesOfDataSource() throws Exception {
        tab(1);
        selectBinding("chart_performance");
        set("test-stichtag", "31.10.2026");
        set("test-fundId", "F001");
        // Strg+Enter im Reiter Bindings testet die Abfrage
        robot.push(javafx.scene.input.KeyCode.SHORTCUT, javafx.scene.input.KeyCode.ENTER);
        WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS,
                () -> robot.lookup("#previewInfo").queryAs(Label.class).getText().contains("Zeilen"));

        assertThat(robot.lookup("#binding-series-name-0").queryAs(ComboBox.class).getItems())
                .containsExactly("nav_date", "nav", "benchmark");
        // alle Spalten übernehmen (mit Rückfrage), dann die Kategorie-Spalte wieder entfernen
        robot.interact(() -> robot.lookup("#binding-series-fromQuery").queryButton().fire());
        ColumnListEditor series = robot.lookup("#binding-series").queryAs(ColumnListEditor.class);
        assertThat(series.value()).containsExactly("nav_date", "nav", "benchmark");
        robot.interact(() -> robot.lookup("#binding-series-remove-0").queryButton().fire());
        assertThat(series.value()).containsExactly("nav", "benchmark");
        assertThat(robot.lookup("#binding-series-example-0").queryAs(Label.class).getText()).isEqualTo("= 100,00");

        var browser = robot.lookup("#tableBrowser").queryAs(javafx.scene.control.TitledPane.class);
        robot.interact(() -> browser.setExpanded(true));
        Label status = robot.lookup("#tableStatus").queryAs(Label.class);
        WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS, () -> status.getText().endsWith("Tabellen"));
        @SuppressWarnings("unchecked")
        javafx.scene.control.TreeView<String> tree = robot.lookup("#tableTree").queryAs(javafx.scene.control.TreeView.class);
        assertThat(tree.getRoot().getChildren()).extracting(javafx.scene.control.TreeItem::getValue)
                .contains("FUND", "FUND_PERFORMANCE");
        set("tableFilter", "nav_d");
        assertThat(tree.getRoot().getChildren()).singleElement().satisfies(t -> {
            assertThat(t.getValue()).isEqualTo("FUND_PERFORMANCE");
            assertThat(t.getChildren()).extracting(javafx.scene.control.TreeItem::getValue).containsExactly("NAV_DATE");
        });
        SqlEditor q = robot.lookup("#binding-query").queryAs(SqlEditor.class);
        robot.interact(() -> {
            q.area().moveTo(0);
            tree.getSelectionModel().select(tree.getRoot().getChildren().getFirst().getChildren().getFirst());
            tree.getOnMouseClicked().handle(new javafx.scene.input.MouseEvent(
                    javafx.scene.input.MouseEvent.MOUSE_CLICKED, 0, 0, 0, 0, javafx.scene.input.MouseButton.PRIMARY,
                    2, false, false, false, false, true, false, false, false, false, false, null));
        });
        assertThat(q.getText()).startsWith("nav_dateSELECT");
    }

    @Test
    void queryFromFileIsEditableAndWrittenOnSave() throws Exception {
        tab(1);
        selectBinding("chart_performance");
        set("binding-queryFile", "sql/performance.sql");
        SqlEditor q = robot.lookup("#binding-query").queryAs(SqlEditor.class);
        Label hint = robot.lookup("#binding-queryFileHint").queryAs(Label.class);
        assertThat(q.isEditable()).isTrue();
        assertThat(q.getText()).isEmpty();
        assertThat(hint.isVisible()).isTrue();
        assertThat(hint.getText()).contains("sql/performance.sql", "angelegt");

        set("binding-query", "SELECT 1 AS eins");
        robot.interact(() -> robot.lookup("#savePresentation").queryButton().fire());
        Path file = workspace.root().resolve("praesentationen/sql/performance.sql");
        assertThat(file).hasContent("SELECT 1 AS eins");

        // erneut bearbeiten und verwerfen: Datei bleibt, Feld zeigt wieder den gespeicherten Stand
        selectBinding("chart_performance");
        set("binding-query", "SELECT 2 AS zwei");
        assertThat(robot.lookup("#savePresentation").queryButton().isDisabled()).isFalse();
        robot.interact(() -> robot.lookup("#discardPresentation").queryButton().fire());
        assertThat(file).hasContent("SELECT 1 AS eins");
        tab(1);
        selectBinding("chart_performance");
        assertThat(robot.lookup("#binding-query").queryAs(SqlEditor.class).getText()).isEqualTo("SELECT 1 AS eins");
        assertThat(robot.lookup("#binding-queryFileHint").queryAs(Label.class).getText())
                .contains("beim Speichern in die Datei geschrieben");
    }

    @Test
    void switchesQueryBetweenInlineAndFile() throws Exception {
        tab(1);
        selectBinding("chart_performance");
        SqlEditor q = robot.lookup("#binding-query").queryAs(SqlEditor.class);
        var inlineMode = robot.lookup("#binding-queryModeInline").queryAs(javafx.scene.control.ToggleButton.class);
        var fileMode = robot.lookup("#binding-queryModeFile").queryAs(javafx.scene.control.ToggleButton.class);
        TextField file = robot.lookup("#binding-queryFile").queryAs(TextField.class);
        String inline = q.getText();
        assertThat(inline).contains("SELECT");
        assertThat(inlineMode.isSelected()).isTrue();
        assertThat(file.getParent().isVisible()).isFalse();

        // „Abfrage aus Datei“: die Abfrage wird in eine neue Datei übernommen, Pfad relativ zur Konfiguration
        Path presentations = workspace.root().resolve("praesentationen");
        dialogs.fileAnswers.add(presentations.resolve("sql/perf.sql"));
        robot.interact(fileMode::fire);
        assertThat(fileMode.isSelected()).isTrue();
        assertThat(inlineMode.isSelected()).isFalse();
        assertThat(file.getParent().isVisible()).isTrue();
        assertThat(file.getText()).isEqualTo("sql/perf.sql");
        assertThat(q.getText()).isEqualTo(inline);
        assertThat(dialogs.questions).anyMatch(t -> t.startsWith("Abfrage in Datei speichern"));
        scrollTo(robot.lookup("#binding-queryMode").query(), 40);
        UiTestSupport.screenshot("binding-query-file");
        robot.interact(() -> robot.lookup("#savePresentation").queryButton().fire());
        assertThat(presentations.resolve("sql/perf.sql")).hasContent(inline);
        var saved = workspace.loadPresentation("monatsreport-fonds").config().bindings().stream()
                .filter(b -> b.shape().equals("chart_performance")).findFirst().orElseThrow();
        assertThat(saved.queryFile()).isEqualTo("sql/perf.sql");
        assertThat(saved.query()).isNull();

        // vorhandene Datei wählen
        java.nio.file.Files.writeString(presentations.resolve("sql/andere.sql"), "SELECT 2 AS zwei");
        selectBinding("chart_performance");
        dialogs.fileAnswers.add(presentations.resolve("sql/andere.sql"));
        fire("binding-queryFileBrowse");
        assertThat(file.getText()).isEqualTo("sql/andere.sql");
        assertThat(q.getText()).isEqualTo("SELECT 2 AS zwei");
        assertThat(robot.lookup("#binding-queryFileHint").queryAs(Label.class).getText())
                .contains("sql/andere.sql", "beim Speichern in die Datei geschrieben");

        // zurück zu „Abfrage hier“: der Inhalt der Datei wird zur Abfrage
        robot.interact(inlineMode::fire);
        assertThat(inlineMode.isSelected()).isTrue();
        assertThat(file.getParent().isVisible()).isFalse();
        assertThat(q.getText()).isEqualTo("SELECT 2 AS zwei");
        Binding b = bindings().getSelectionModel().getSelectedItem();
        assertThat(b.queryFile).isNull();
        assertThat(b.query).isEqualTo("SELECT 2 AS zwei");

        // leere Abfrage: Dateiauswahl; abgebrochen bleibt „Abfrage hier“
        set("binding-query", "");
        robot.interact(fileMode::fire);
        assertThat(inlineMode.isSelected()).isTrue();
        assertThat(dialogs.questions).contains("Abfrage-Datei wählen");
    }

    @Test
    void checksAndSeriesReadQueriesFromFiles() throws Exception {
        set("check-query-0File", "sql/pruefung.sql");
        assertThat(robot.lookup("#check-query-0ModeFile").queryAs(javafx.scene.control.ToggleButton.class)
                .isSelected()).isTrue();
        set("check-query-0", "SELECT 1 AS befund");
        set("series-queryFile", "sql/serie.sql");
        set("series-query", "SELECT fund_id FROM fund WHERE fund_id = 'F002'");
        fire("series-resolve");
        WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS,
                () -> !robot.lookup("#series-info").queryAs(Label.class).getText().contains("ermittelt"));
        assertThat(robot.lookup("#series-info").queryAs(Label.class).getText()).isEqualTo("1 Wert(e): F002");
        robot.interact(() -> robot.lookup("#savePresentation").queryButton().fire());

        Path presentations = workspace.root().resolve("praesentationen");
        assertThat(presentations.resolve("sql/pruefung.sql")).hasContent("SELECT 1 AS befund");
        assertThat(presentations.resolve("sql/serie.sql")).hasContent("SELECT fund_id FROM fund WHERE fund_id = 'F002'");
        var config = workspace.loadPresentation("monatsreport-fonds").config();
        assertThat(config.checks().getFirst().queryFile()).isEqualTo("sql/pruefung.sql");
        assertThat(config.checks().getFirst().query()).isNull();
        assertThat(config.series().queryFile()).isEqualTo("sql/serie.sql");
        assertThat(config.series().query()).isNull();
    }

    @Test
    void completesTablesAndColumnsFromTheDataSource() throws Exception {
        tab(1);
        selectBinding("chart_performance");
        SqlEditor q = robot.lookup("#binding-query").queryAs(SqlEditor.class);
        robot.interact(() -> {
            q.setText("SELECT p. FROM fund_performance p");
            q.requestFocus();
            q.area().moveTo("SELECT p.".length());
        });
        scrollTo(robot.lookup("#binding-queryMode").query(), 40);
        WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS, () -> {
            robot.interact(() -> q.showCompletion(true));
            return !q.visibleSuggestions().isEmpty();
        });
        assertThat(q.visibleSuggestions()).extracting(SqlCompletion.Suggestion::text)
                .containsExactly("fund_id", "nav_date", "nav", "benchmark");
        UiTestSupport.screenshotWithPopups("sql-completion");
        robot.interact(q::accept);
        assertThat(q.getText()).isEqualTo("SELECT p.fund_id FROM fund_performance p");
        assertThat(bindings().getSelectionModel().getSelectedItem().query)
                .isEqualTo("SELECT p.fund_id FROM fund_performance p");
    }

    @Test
    void largeEditorReturnsTheEditedQuery() throws Exception {
        var schema = new SchemaCache(id -> () -> List.of(
                new com.pptupdater.core.data.TableInfo("FUND", List.of("FUND_ID", "FUND_NAME", "CURRENCY")),
                new com.pptupdater.core.data.TableInfo("FUND_PERFORMANCE", List.of("FUND_ID", "NAV_DATE", "NAV"))),
                Runnable::run);
        @SuppressWarnings("unchecked")
        javafx.scene.control.Dialog<String>[] dialog = new javafx.scene.control.Dialog[1];
        robot.interact(() -> {
            dialog[0] = SqlEditorWindow.create(robot.listTargetWindows().getFirst(), "Abfrage bearbeiten",
                    "SELECT fund_id\nFROM fund", null, schema, "fondsdaten", new AppSettings(prefs));
            dialog[0].show();
        });
        WaitForAsyncUtils.waitForFxEvents();
        @SuppressWarnings("unchecked")
        javafx.scene.control.TreeView<String> tree = robot.lookup("#largeTableTree")
                .queryAs(javafx.scene.control.TreeView.class);
        assertThat(tree.getRoot().getChildren()).extracting(javafx.scene.control.TreeItem::getValue)
                .containsExactly("FUND", "FUND_PERFORMANCE");
        SqlEditor editor = robot.lookup("#largeSqlEditor").queryAs(SqlEditor.class);
        assertThat(editor.getText()).isEqualTo("SELECT fund_id\nFROM fund");
        UiTestSupport.screenshot("sql-editor-window", dialog[0].getDialogPane().getScene());
        robot.interact(() -> {
            editor.setText("SELECT fund_name FROM fund");
            ((javafx.scene.control.Button) dialog[0].getDialogPane().lookupButton(
                    dialog[0].getDialogPane().getButtonTypes().getFirst())).fire();
        });
        assertThat(dialog[0].getResult()).isEqualTo("SELECT fund_name FROM fund");
    }

    @Test
    void undoAndRedoChangesOutsideTextFields() throws Exception {
        set("pres-output", "Bericht_{stichtag}.pptx");
        tab(1);
        selectBinding("txt_kommentar");
        robot.interact(() -> robot.lookup("#removeBinding").queryButton().fire());
        assertThat(bindings().getItems()).hasSize(DEMO_BINDINGS - 1);
        robot.interact(() -> robot.lookup("#bindingTable").query().requestFocus());

        robot.push(javafx.scene.input.KeyCode.SHORTCUT, javafx.scene.input.KeyCode.Z);
        assertThat(bindings().getItems()).hasSize(DEMO_BINDINGS);
        assertThat(robot.lookup("#pres-output").queryAs(TextField.class).getText()).isEqualTo("Bericht_{stichtag}.pptx");

        robot.interact(() -> robot.lookup("#ribbonUndo").queryButton().fire());
        assertThat(robot.lookup("#pres-output").queryAs(TextField.class).getText())
                .isEqualTo("Monatsreport_{fundId}_{stichtag}.pptx");
        assertThat(robot.lookup("#savePresentation").queryButton().isDisabled()).as("wie gespeichert").isTrue();
        assertThat(robot.lookup("#ribbonUndo").queryButton().isDisabled()).isTrue();

        robot.push(javafx.scene.input.KeyCode.SHORTCUT, javafx.scene.input.KeyCode.Y);
        robot.interact(() -> robot.lookup("#ribbonRedo").queryButton().fire());
        assertThat(bindings().getItems()).hasSize(DEMO_BINDINGS - 1);
        assertThat(robot.lookup("#savePresentation").queryButton().isDisabled()).isFalse();
    }

    private PresentationsView view() {
        javafx.scene.Node n = robot.lookup("#bindingTable").query();
        while (!(n instanceof PresentationsView)) {
            n = n.getParent();
        }
        return (PresentationsView) n;
    }

    @Test
    void movesBindingByDragAndCreatesPresentationFromDroppedFile() throws Exception {
        tab(1);
        assertThat(robot.lookup("#bindingTable").queryAs(TableView.class).getRowFactory()).isNotNull();
        robot.interact(() -> assertThat(view().moveBinding(10, 0)).isTrue());
        assertThat(bindings().getItems()).extracting(b -> b.shape).startsWith("txt_kommentar", "txt_stichtag");
        assertThat(bindings().getSelectionModel().getSelectedIndex()).isZero();
        robot.interact(() -> robot.lookup("#savePresentation").queryButton().fire());
        assertThat(workspace.loadPresentation("monatsreport-fonds").config().bindings().getFirst().shape())
                .isEqualTo("txt_kommentar");

        dialogs.textAnswers.add("Aus Datei");
        robot.interact(() -> view().createFrom(java.util.Optional.of(EXAMPLES.resolve("Monatsreport_Template.pptx"))));
        assertThat(robot.lookup("#editorTitle").queryAs(Label.class).getText()).isEqualTo("Aus Datei");
    }

    @Test
    void asksBeforeOverwritingChangesMadeElsewhere() throws Exception {
        var file = workspace.presentationFile("monatsreport-fonds");
        java.nio.file.Files.setLastModifiedTime(file, java.nio.file.attribute.FileTime.fromMillis(
                java.nio.file.Files.getLastModifiedTime(file).toMillis() + 60_000));
        set("pres-output", "Geaendert_{stichtag}.pptx");

        dialogs.confirmAnswer = false;
        robot.interact(() -> robot.lookup("#savePresentation").queryButton().fire());
        assertThat(dialogs.questions).anyMatch(q -> q.startsWith("Die Präsentation „Monatsreport Fonds“ wurde"
                + " inzwischen geändert"));
        assertThat(workspace.loadPresentation("monatsreport-fonds").config().output())
                .isEqualTo("Monatsreport_{fundId}_{stichtag}.pptx");
        assertThat(robot.lookup("#savePresentation").queryButton().isDisabled()).as("weiter ungespeichert").isFalse();

        dialogs.confirmAnswer = true;
        robot.interact(() -> robot.lookup("#savePresentation").queryButton().fire());
        assertThat(workspace.loadPresentation("monatsreport-fonds").config().output())
                .isEqualTo("Geaendert_{stichtag}.pptx");
    }

    @Test
    void keepsAndEditsChecks() throws Exception {
        assertThat(robot.lookup("#check-name-0").queryAs(TextField.class).getText())
                .isEqualTo("Risikoallokation ergibt 100 %");
        robot.interact(() -> robot.lookup("#addCheck").queryButton().fire());
        set("check-name-2", "Fondsname vorhanden");
        @SuppressWarnings("unchecked")
        ComboBox<String> src = robot.lookup("#check-source-2").queryAs(ComboBox.class);
        robot.interact(() -> src.setValue("fondsdaten"));
        set("check-query-2", "SELECT fund_id FROM fund WHERE fund_name IS NULL");
        robot.interact(() -> robot.lookup("#check-blocking-2").queryAs(javafx.scene.control.CheckBox.class)
                .setSelected(true));
        robot.clickOn("#savePresentation");

        var checks = workspace.loadPresentation("monatsreport-fonds").config().checks();
        assertThat(checks).extracting(com.pptupdater.core.config.CheckConfig::name).containsExactly(
                "Risikoallokation ergibt 100 %", "Kennzahlen zum Stichtag vorhanden", "Fondsname vorhanden");
        assertThat(checks.get(1).blocking()).isTrue();
        assertThat(checks.get(2)).isEqualTo(new com.pptupdater.core.config.CheckConfig("Fondsname vorhanden",
                "fondsdaten", "SELECT fund_id FROM fund WHERE fund_name IS NULL", null, true));
    }

    @Test
    void editsRulesAndLongChartMapping() throws Exception {
        tab(1);
        selectBinding("tbl_kennzahlen");
        assertThat(robot.lookup("#binding-rules").queryAs(javafx.scene.control.TextArea.class).getText())
                .isEqualTo("value_month < 0: color=C00000\nvalue_ytd < 0: color=C00000");
        set("binding-rules", "value_ytd < 0: fill=FFC7CE, bold");
        selectBinding("chart_performance");
        set("binding-series", "");
        set("binding-seriesColumn", "fund_id");
        set("binding-valueColumn", "nav");
        robot.clickOn("#savePresentation");

        var saved = workspace.loadPresentation("monatsreport-fonds").config().bindings();
        assertThat(saved.get(3).rules()).containsExactly("value_ytd < 0: fill=FFC7CE, bold");
        assertThat(saved.get(4).mapping()).isEqualTo(new com.pptupdater.core.config.ChartMapping(
                "nav_date", List.of(), "fund_id", "nav"));
    }

    @Test
    void createsPresentationFromTemplateAndBindsShape() throws Exception {
        dialogs.fileAnswers.add(EXAMPLES.resolve("Monatsreport_Template.pptx"));
        dialogs.textAnswers.add("Quartalsbericht");
        robot.clickOn("#addPresentation");

        assertThat(robot.lookup("#editorTitle").queryAs(Label.class).getText()).isEqualTo("Quartalsbericht");
        assertThat(robot.lookup("#presentationEditorList").queryAs(ListView.class).getItems().size()).isEqualTo(4);
        assertThat(robot.lookup("#pres-output").queryAs(TextField.class).getText())
                .isEqualTo("Quartalsbericht_{stichtag}.pptx");
        assertThat(robot.lookup("#outputPreview").queryAs(Label.class).getText()).startsWith("Beispiel: Quartalsbericht_");

        tab(2);
        robot.interact(() -> shapes().getSelectionModel().select(shapes().getItems().stream()
                .filter(s -> s.name().equals("txt_stichtag")).findFirst().orElseThrow()));
        robot.clickOn("#bindShape");
        assertThat(bindings().getItems()).singleElement().satisfies(b -> {
            assertThat(b.shape).isEqualTo("txt_stichtag");
            assertThat(b.type).isEqualTo(BindingType.TEXT);
        });
        robot.clickOn("#savePresentation");

        assertThat(UiTestSupport.toasts(robot)).anyMatch(t -> t.startsWith("Gespeichert. Die Präsentation ist bereit"));
        assertThat(workspace.loadPresentation("quartalsbericht").config().bindings()).hasSize(1);
    }

    @Test
    void reportsProblemsButStillSaves() throws Exception {
        tab(1);
        robot.clickOn("#addBinding");
        set("binding-shape", "gibt_es_nicht");
        @SuppressWarnings("unchecked")
        ComboBox<BindingType> type = robot.lookup("#binding-type").queryAs(ComboBox.class);
        robot.interact(() -> type.setValue(BindingType.TABLE));
        robot.clickOn("#savePresentation");

        assertThat(banner()).startsWith("Gespeichert, aber noch nicht lauffähig:")
                .contains("Binding 'gibt_es_nicht': 'source' fehlt")
                .contains("Binding 'gibt_es_nicht': Shape nicht in der Vorlage gefunden");
        assertThat(robot.lookup("#presentationBanner").queryAs(Label.class).getMinHeight())
                .as("Meldungen werden nicht abgeschnitten").isEqualTo(javafx.scene.layout.Region.USE_PREF_SIZE);

        // Viele Probleme: Leiste scrollt, statt den Editor zu verdrängen
        robot.interact(() -> robot.lookup("#checkPresentation").queryButton().fire());
        robot.interact(() -> robot.lookup("#presentationBanner").queryAs(Label.class)
                .setText("Probleme:\n" + "• Binding 'x': Meldung\n".repeat(30)));
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(robot.lookup("#presentationBannerScroll").queryAs(javafx.scene.control.ScrollPane.class)
                .getHeight()).isLessThanOrEqualTo(222);
        assertThat(workspace.loadPresentation("monatsreport-fonds").config().bindings()).hasSize(DEMO_BINDINGS + 1);
    }

    @Test
    void filtersBindingsAndKeepsOrderAndUndo() throws Exception {
        tab(1);
        set("bindingFilter", "chart_r");
        assertThat(bindings().getItems()).extracting(b -> b.shape).containsExactly("chart_risiko",
                "chart_risiko_rendite");
        assertThat(robot.lookup("#bindingFilterCount").queryAs(Label.class).getText())
                .isEqualTo("2 von " + DEMO_BINDINGS);
        // Umsortieren nur ohne Filter
        selectBinding("chart_risiko");
        assertThat(robot.lookup("#moveBindingUp").queryButton().isDisabled()).isTrue();
        assertThat(robot.lookup("#bindingReorderHint").query().isVisible()).isTrue();

        // mehrere Wörter: alle müssen vorkommen (Shape, Bibliotheks-Abfrage)
        set("bindingFilter", "STATUS fonds/");
        assertThat(bindings().getItems()).extracting(b -> b.shape)
                .containsExactly("ampel_status", "balken_quote", "txt_quote");
        // Foliennummer aus der Spalte „Folie“
        set("bindingFilter", "");
        String slide = (String) bindings().getColumns().getFirst().getCellData(
                bindings().getItems().stream().filter(b -> b.shape.equals("chart_risiko")).findFirst().orElseThrow());
        assertThat(slide).isNotEmpty();
        set("bindingFilter", "folie " + slide.split(", ")[0]);
        assertThat(bindings().getItems()).extracting(b -> b.shape).contains("chart_risiko");
        UiTestSupport.screenshot("presentations-bindings-filter");

        // Entfernen und Rückgängig mit gesetztem Filter
        set("bindingFilter", "risiko/risikoklassen");
        selectBinding("chart_risiko");
        robot.interact(() -> robot.lookup("#removeBinding").queryButton().fire());
        assertThat(bindings().getItems()).isEmpty();
        robot.interact(() -> robot.lookup("#ribbonUndo").queryButton().fire());
        assertThat(bindings().getItems()).extracting(b -> b.shape).containsExactly("chart_risiko");
        assertThat(bindings().getSelectionModel().getSelectedItem().shape).isEqualTo("chart_risiko");

        // Esc leert den Filter
        robot.interact(() -> robot.lookup("#bindingFilter").query().requestFocus());
        robot.push(javafx.scene.input.KeyCode.ESCAPE);
        assertThat(bindings().getItems()).hasSize(DEMO_BINDINGS);
        assertThat(robot.lookup("#bindingFilterCount").queryAs(Label.class).getText()).isEmpty();

        // Strg+F springt aus einem anderen Reiter ins Suchfeld
        tab(0);
        robot.interact(() -> robot.lookup("#pres-name").query().requestFocus());
        robot.push(javafx.scene.input.KeyCode.SHORTCUT, javafx.scene.input.KeyCode.F);
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(robot.lookup("#bindingFilter").query().isFocused()).isTrue();

        // Neues Binding leert den Filter, damit es sichtbar ist
        set("bindingFilter", "risiko");
        fire("addBinding");
        assertThat(robot.lookup("#bindingFilter").queryAs(TextField.class).getText()).isEmpty();
        assertThat(bindings().getItems()).hasSize(DEMO_BINDINGS + 1);
        assertThat(bindings().getSelectionModel().getSelectedIndex()).isEqualTo(DEMO_BINDINGS);
    }

    @Test
    void addsParameterAndMovesBindings() throws Exception {
        robot.clickOn("#addParameter");
        set("param-name-2", "region");
        robot.clickOn("#savePresentation");
        assertThat(workspace.loadPresentation("monatsreport-fonds").config().parameters().keySet())
                .containsExactly("stichtag", "fundId", "region");

        tab(1);
        selectBinding("txt_kommentar");
        robot.clickOn("#moveBindingUp");
        robot.clickOn("#savePresentation");
        var order = workspace.loadPresentation("monatsreport-fonds").config().bindings().stream()
                .map(b -> b.shape()).toList();
        assertThat(order.subList(9, 11)).containsExactly("txt_kommentar", "txt_quote");
    }

    @Test
    void editsSeriesAndResolvesValues() throws Exception {
        var enabled = robot.lookup("#series-enabled").queryAs(javafx.scene.control.CheckBox.class);
        assertThat(enabled.isSelected()).isTrue();
        @SuppressWarnings("unchecked")
        ComboBox<String> parameter = robot.lookup("#series-parameter").queryAs(ComboBox.class);
        assertThat(parameter.getValue()).isEqualTo("fundId");
        assertThat(parameter.getItems()).containsExactly("stichtag", "fundId");
        assertThat(robot.lookup("#series-query").queryAs(SqlEditor.class).getText())
                .isEqualTo("SELECT fund_id FROM fund ORDER BY fund_id");

        fire("series-resolve");
        WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS,
                () -> robot.lookup("#series-info").queryAs(Label.class).getText().contains("Wert"));
        assertThat(robot.lookup("#series-info").queryAs(Label.class).getText()).isEqualTo("2 Wert(e): F001, F002");
        var scroll = robot.lookup("#generalScroll").queryAs(javafx.scene.control.ScrollPane.class);
        robot.interact(() -> scroll.setVvalue(1));
        UiTestSupport.screenshot("presentations-series");

        robot.interact(() -> enabled.setSelected(false));
        robot.clickOn("#savePresentation");
        assertThat(workspace.loadPresentation("monatsreport-fonds").config().series()).isNull();

        robot.interact(() -> enabled.setSelected(true));
        robot.interact(() -> parameter.setValue("fundId"));
        set("series-values", "F002\nF001");
        robot.clickOn("#savePresentation");
        // nach dem Speichern ohne Serie sind Abfrage und Datenquelle geleert: nur feste Werte, das ist gültig
        var series = workspace.loadPresentation("monatsreport-fonds").config().series();
        assertThat(series.values()).containsExactly("F002", "F001");
        assertThat(series.query()).isNull();
        assertThat(UiTestSupport.toasts(robot)).anyMatch(t -> t.startsWith("Gespeichert. Die Präsentation ist bereit"));
    }

    private javafx.scene.shape.Rectangle box(String name) {
        return robot.lookup("#box-" + name).queryAs(javafx.scene.shape.Rectangle.class);
    }

    private String previewLabel() {
        return robot.lookup("#previewLabel").queryAs(Label.class).getText();
    }

    @Test
    void slidePreviewShowsClickableShapes() throws Exception {
        tab(3);
        WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS, () -> previewLabel().equals(FIRST_SLIDE));
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(box("txt_fondsname").getStyleClass()).contains("shape-bound");
        assertThat(box("txt_hinweis").getStyleClass()).contains("shape-unbound");

        robot.interact(() -> box("txt_hinweis").getOnMouseClicked().handle(null));
        assertThat(robot.lookup("#previewShapeInfo").queryAs(Label.class).getText())
                .isEqualTo("txt_hinweis · Text · nicht gebunden");
        var action = robot.lookup("#previewAction").queryButton();
        assertThat(action.getText()).isEqualTo("Binding anlegen");
        robot.interact(action::fire);
        assertThat(bindings().getItems()).extracting(b -> b.shape).contains("txt_hinweis");
        assertThat(bindings().getSelectionModel().getSelectedItem().shape).isEqualTo("txt_hinweis");

        tab(3);
        assertThat(box("txt_hinweis").getStyleClass()).contains("shape-bound");
        robot.interact(() -> robot.lookup("#previewNext").queryButton().fire());
        WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS, () -> previewLabel().equals("Folie 2 von 19"));
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(box("txt_kommentar").getStyleClass()).contains("shape-manual");
        robot.interact(() -> box("tbl_kennzahlen").getOnMouseClicked().handle(null));
        assertThat(robot.lookup("#previewAction").queryButton().getText()).isEqualTo("Binding öffnen");
        UiTestSupport.screenshot("presentations-preview");
    }

    @Test
    void renamesShapeInSlidePreviewAndAdjustsBindings() throws Exception {
        java.nio.file.Path template = workspace.loadPresentation("monatsreport-fonds").templatePath();
        tab(3);
        WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS, () -> previewLabel().equals(FIRST_SLIDE));
        WaitForAsyncUtils.waitForFxEvents();

        // nicht gebunden: nur umbenennen, ohne Rückfrage
        robot.interact(() -> box("txt_hinweis").getOnMouseClicked().handle(null));
        var rename = robot.lookup("#previewRename").queryButton();
        assertThat(rename.isVisible()).isTrue();
        dialogs.textAnswers.add("txt_hinweis_neu");
        robot.interact(rename::fire);
        WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS, () -> robot.lookup("#box-txt_hinweis_neu").tryQuery()
                .isPresent());
        assertThat(com.pptupdater.core.pptx.TemplateShapes.read(template))
                .extracting(com.pptupdater.core.pptx.TemplateShapes.ShapeInfo::name)
                .contains("txt_hinweis_neu").doesNotContain("txt_hinweis");
        assertThat(robot.lookup("#previewShapeInfo").queryAs(Label.class).getText())
                .isEqualTo("txt_hinweis_neu · Text · nicht gebunden");

        // gebunden: Rückfrage nennt die Präsentation, Binding folgt dem neuen Namen (gespeichert)
        robot.interact(() -> box("txt_fondsname").getOnMouseClicked().handle(null));
        dialogs.textAnswers.add("txt_fonds");
        robot.interact(() -> robot.lookup("#previewRename").queryButton().fire());
        WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS, () -> robot.lookup("#box-txt_fonds").tryQuery().isPresent());
        assertThat(dialogs.questions).anyMatch(q -> q.startsWith("Shape „txt_fondsname“ umbenennen?")
                && q.contains("Monatsreport"));
        assertThat(box("txt_fonds").getStyleClass()).contains("shape-bound");
        assertThat(workspace.loadPresentation("monatsreport-fonds").config().bindings())
                .extracting(com.pptupdater.core.config.BindingConfig::shape)
                .contains("txt_fonds").doesNotContain("txt_fondsname");
        assertThat(previewLabel()).isEqualTo(FIRST_SLIDE);
        UiTestSupport.screenshot("presentations-preview-rename");

        // Name, den es auf der Folie schon gibt: Meldung, nichts geändert
        robot.interact(() -> box("txt_fonds").getOnMouseClicked().handle(null));
        dialogs.textAnswers.add("txt_hinweis_neu");
        robot.interact(() -> robot.lookup("#previewRename").queryButton().fire());
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(robot.lookup("#presentationBanner").queryLabeled().getText())
                .isEqualTo("Shape nicht umbenannt: Auf Folie 1 gibt es schon ein Shape „txt_hinweis_neu“");
        assertThat(box("txt_fonds")).isNotNull();
    }

    @Test
    void asksBeforeDiscardingChangesAndDeletes() throws Exception {
        workspace.duplicatePresentation("monatsreport-fonds", "Zweite");
        robot.clickOn("#nav-run");
        robot.clickOn("#nav-presentations");
        WaitForAsyncUtils.waitForFxEvents();
        @SuppressWarnings("unchecked")
        ListView<Object> list = robot.lookup("#presentationEditorList").queryAs(ListView.class);
        assertThat(list.getItems()).hasSize(4);

        set("pres-name", "Geändert");
        dialogs.saveAnswer = Dialogs.SaveChoice.CANCEL;
        robot.interact(() -> list.getSelectionModel().select(1));
        assertThat(dialogs.questions).last().asString().startsWith("Möchten Sie die Änderungen an „");
        assertThat(robot.lookup("#pres-name").queryAs(TextField.class).getText()).isEqualTo("Geändert");

        // „Speichern“: speichert und wechselt
        Object first = list.getSelectionModel().getSelectedItem();
        dialogs.saveAnswer = Dialogs.SaveChoice.SAVE;
        robot.interact(() -> list.getSelectionModel().select(1));
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(list.getSelectionModel().getSelectedIndex()).isEqualTo(1);
        assertThat(workspace.presentations()).anySatisfy(p -> assertThat(p.displayName()).isEqualTo("Geändert"));
        assertThat(first).isNotNull();

        dialogs.confirmAnswer = true;
        set("pres-name", "Nochmal");
        robot.clickOn("#discardPresentation");
        robot.clickOn("#deletePresentation");
        assertThat(list.getItems()).hasSize(3);
        assertThat(workspace.presentations()).hasSize(3);
    }
}
