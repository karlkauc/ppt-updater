package com.pptupdater.ui;

import com.pptupdater.core.i18n.I18n;
import static com.pptupdater.core.i18n.I18n.tr;
import static org.assertj.core.api.Assertions.assertThat;

import com.pptupdater.core.workspace.Workspace;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.prefs.Preferences;
import javafx.scene.control.CheckBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.input.KeyCode;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testfx.api.FxRobot;
import org.testfx.util.WaitForAsyncUtils;

/**
 * Screenshots der englischen Oberfläche für das englische Handbuch ({@code en-<name>.png}). Die Abläufe entsprechen
 * den Tests, die die deutschen Screenshots gleichen Namens erzeugen.
 */
class EnglishScreenshotsTest {

    private static String previousLanguage;

    @TempDir
    Path dir;

    private final Preferences prefs = UiTestSupport.freshPreferences();
    private final FxRobot robot = new FxRobot();

    @BeforeAll
    static void english() {
        previousLanguage = System.getProperty(I18n.PROPERTY);
        System.setProperty(I18n.PROPERTY, "en");
    }

    @AfterAll
    static void german() {
        if (previousLanguage == null) {
            System.clearProperty(I18n.PROPERTY);
        } else {
            System.setProperty(I18n.PROPERTY, previousLanguage);
        }
        I18n.force(I18n.Language.GERMAN);
    }

    @AfterEach
    void tearDown() throws Exception {
        UiTestSupport.stop(prefs);
    }

    private Workspace demo() throws Exception {
        return DemoWorkspace.create(dir.resolve("Demo"));
    }

    private void startDemo() throws Exception {
        UiTestSupport.start(prefs, demo().root());
        assertThat(I18n.english()).isTrue();
    }

    private Label label(String id) {
        return robot.lookup("#" + id).queryAs(Label.class);
    }

    private void fire(String id) {
        var button = robot.lookup("#" + id).queryButton();
        robot.interact(button::fire);
    }

    private void waitFor(String selector) throws Exception {
        WaitForAsyncUtils.waitFor(60, TimeUnit.SECONDS, () -> robot.lookup(selector).tryQuery().isPresent());
        WaitForAsyncUtils.waitForFxEvents();
    }

    private void set(String id, String text) {
        var node = robot.lookup("#" + id).query();
        robot.interact(() -> {
            if (node instanceof SqlEditor e) {
                e.setText(text);
            } else {
                ((TextField) node).setText(text);
            }
        });
    }

    // ---- Hauptfenster und Datei-Ansicht ----

    @Test
    void welcomeRecent() throws Exception {
        Path a = Files.createDirectories(dir.resolve("Berichte A"));
        Path b = Files.createDirectories(dir.resolve("Berichte B"));
        AppSettings settings = new AppSettings(prefs);
        settings.setWorkspace(a);
        settings.setWorkspace(b);
        settings.setWorkspace(a);
        settings.clearWorkspace();

        UiTestSupport.start(prefs, null);
        var recent = robot.lookup("#recentWorkspaces").queryAs(javafx.scene.layout.VBox.class);
        assertThat(robot.from(recent).lookup(".hyperlink").queryAll()).hasSize(2);
        UiTestSupport.screenshot("en-welcome-recent");
    }

    @Test
    void main() throws Exception {
        startDemo();
        assertThat(robot.lookup("#nav-run").queryAs(ToggleButton.class).isSelected()).isTrue();
        UiTestSupport.screenshot("en-main");
    }

    @Test
    void colors() throws Exception {
        startDemo();
        robot.interact(() -> robot.lookup("#nav-colors").queryAs(ToggleButton.class).fire());
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(robot.lookup("#color-name-0").tryQuery()).isPresent();
        UiTestSupport.screenshot("en-colors");
    }

    @Test
    void backstage() throws Exception {
        new AppSettings(prefs).setTheme(ThemeManager.Mode.LIGHT);
        startDemo();
        robot.clickOn("#fileButton");
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(robot.lookup("#recentWorkspaces").tryQuery()).isPresent();
        UiTestSupport.screenshot("en-backstage");

        robot.clickOn("#bs-info");
        assertThat(robot.lookup("#infoFacts").tryQuery()).isPresent();
        UiTestSupport.screenshot("en-backstage-info");
    }

    @Test
    void keyTipsCommands() throws Exception {
        startDemo();
        robot.push(KeyCode.ALT);
        robot.push(KeyCode.P);
        WaitForAsyncUtils.waitForFxEvents();
        KeyTips keyTips = robot.lookup(".main-view").queryAs(MainView.class).keyTips();
        assertThat(keyTips.level()).isEqualTo(KeyTips.Level.COMMANDS);
        assertThat(robot.lookup("#nav-presentations").queryAs(ToggleButton.class).isSelected()).isTrue();
        UiTestSupport.screenshot("en-keytips-commands");
        robot.push(KeyCode.ESCAPE);
        robot.push(KeyCode.ESCAPE);
    }

    @Test
    void ribbonContextual() throws Exception {
        startDemo();
        robot.clickOn("#nav-presentations");
        TabPane tabs = robot.lookup(".presentations-view .tab-pane").queryAs(TabPane.class);
        robot.interact(() -> tabs.getSelectionModel().select(1));
        robot.clickOn("#ribbon-bindingtools");
        WaitForAsyncUtils.waitForFxEvents();
        UiTestSupport.screenshot("en-ribbon-contextual");
    }

    @Test
    void darkPresentations() throws Exception {
        new AppSettings(prefs).setTheme(ThemeManager.Mode.LIGHT);
        startDemo();
        robot.clickOn("#ribbon-view");
        robot.clickOn("#view-theme-dark");
        robot.clickOn("#nav-presentations");
        UiTestSupport.screenshot("en-dark-presentations");
        // zurück auf hell, damit andere Tests nicht dunkel starten
        robot.clickOn("#ribbon-view");
        robot.clickOn("#view-theme-light");
        assertThat(new AppSettings(prefs).theme()).isEqualTo(ThemeManager.Mode.LIGHT);
    }

    // ---- Datenquellen ----

    @Test
    void dataSources() throws Exception {
        UiTestSupport.start(prefs, demo().root(), path -> { }, new TestDialogs(),
                Map.of("CRM_PASSWORD", "geheim")::get, UiTestSupport.windowsLikeStore());
        robot.clickOn("#nav-datasources");
        WaitForAsyncUtils.waitForFxEvents();
        String connecting = label("testResult").getText();
        fire("testConnection");
        WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS,
                () -> label("testResult").getText().startsWith(tr("Verbunden: %s", "")));
        assertThat(label("testResult").getText()).isNotEqualTo(connecting).contains("H2");
        UiTestSupport.screenshot("en-datasources");
    }

    @Test
    @SuppressWarnings("unchecked")
    void inlineDataSource() throws Exception {
        UiTestSupport.start(prefs, demo().root(), path -> { }, new TestDialogs(), name -> null,
                UiTestSupport.windowsLikeStore());
        robot.clickOn("#nav-datasources");
        robot.clickOn("#addDataSource");
        var id = robot.lookup("#ds-id").queryAs(javafx.scene.control.TextField.class);
        var type = robot.lookup("#ds-type").queryAs(javafx.scene.control.ComboBox.class);
        robot.interact(() -> {
            id.setText("targets");
            type.setValue(com.pptupdater.core.config.SourceType.INLINE);
        });
        var tables = robot.lookup("#ds-tables").queryAs(javafx.scene.control.TextArea.class);
        robot.interact(() -> tables.setText("[targets]\nfund;target;as_of\nF001;5.0;2026-12-31\nF002;4.2;2026-12-31"));
        fire("testConnection");
        WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS,
                () -> label("testResult").getText().startsWith(tr("Verbunden: %s", "")));
        assertThat(label("testResult").getText()).contains("Fixed values: 1 table(s)");
        UiTestSupport.screenshot("en-datasources-inline");
    }

    @Test
    @SuppressWarnings("unchecked")
    void csvDataSource() throws Exception {
        java.nio.file.Path root = demo().root();
        java.nio.file.Files.createDirectories(root.resolve("data"));
        java.nio.file.Files.writeString(root.resolve("data/export.csv"), "fund,volume\nF001,1234.5\nF002,99\n");
        UiTestSupport.start(prefs, root, path -> { }, new TestDialogs(), name -> null,
                UiTestSupport.windowsLikeStore());
        robot.clickOn("#nav-datasources");
        robot.clickOn("#addDataSource");
        var id = robot.lookup("#ds-id").queryAs(javafx.scene.control.TextField.class);
        var type = robot.lookup("#ds-type").queryAs(javafx.scene.control.ComboBox.class);
        robot.interact(() -> {
            id.setText("export");
            type.setValue(com.pptupdater.core.config.SourceType.CSV);
        });
        var file = robot.lookup("#ds-file").queryAs(javafx.scene.control.TextField.class);
        robot.interact(() -> file.setText("data/export.csv"));
        fire("testConnection");
        WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS,
                () -> label("testResult").getText().startsWith(tr("Verbunden: %s", "")));
        assertThat(label("testResult").getText()).contains("CSV file: 1 table(s)");
        UiTestSupport.screenshot("en-datasources-file");
    }

    @Test
    @SuppressWarnings("unchecked")
    void restDataSource() throws Exception {
        com.sun.net.httpserver.HttpServer server = com.sun.net.httpserver.HttpServer.create(
                new java.net.InetSocketAddress(java.net.InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/api/funds", exchange -> {
            byte[] body = "{\"items\": [{\"id\": \"F001\"}]}".getBytes();
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            UiTestSupport.start(prefs, demo().root(), path -> { }, new TestDialogs(), name -> null,
                    UiTestSupport.windowsLikeStore());
            robot.clickOn("#nav-datasources");
            robot.clickOn("#addDataSource");
            var id = robot.lookup("#ds-id").queryAs(javafx.scene.control.TextField.class);
            var type = robot.lookup("#ds-type").queryAs(javafx.scene.control.ComboBox.class);
            robot.interact(() -> {
                id.setText("kpi-api");
                type.setValue(com.pptupdater.core.config.SourceType.REST);
            });
            var base = robot.lookup("#ds-baseUrl").queryAs(javafx.scene.control.TextField.class);
            var endpoints = robot.lookup("#ds-endpoints").queryAs(javafx.scene.control.TextArea.class);
            robot.interact(() -> {
                base.setText("http://127.0.0.1:" + server.getAddress().getPort() + "/api");
                endpoints.setText("funds = /funds | items\nkpis = /funds/:fundId/kpis?asOf=:asOfDate | data");
            });
            fire("testConnection");
            WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS,
                    () -> label("testResult").getText().startsWith(tr("Verbunden: %s", "")));
            assertThat(label("testResult").getText()).contains("REST interface: 1 table(s) loaded");
            UiTestSupport.screenshot("en-datasources-rest");
        } finally {
            server.stop(0);
        }
    }

    // ---- Ausführen ----

    @Test
    void runFormResultHistory() throws Exception {
        startDemo();
        DatePicker date = robot.lookup("#param-asOfDate").queryAs(DatePicker.class);
        robot.interact(() -> date.getEditor().setText("31.10.2026"));
        set("param-fundId", "F001");
        UiTestSupport.screenshot("en-run-form");
        robot.clickOn("#runButton");
        waitFor("#resultStatus");
        assertThat(label("resultFile").getText()).isEqualTo("MonthlyReport_F001_2026-10-31.pptx");

        TableView<?> table = robot.lookup("#protocolTable").queryAs(TableView.class);
        robot.interact(() -> table.getSelectionModel().select(3));
        UiTestSupport.screenshot("en-run-result");

        ListView<?> history = robot.lookup("#runHistory").queryAs(ListView.class);
        set("param-fundId", "F002");
        fire("runButton");
        WaitForAsyncUtils.waitFor(60, TimeUnit.SECONDS, () -> history.getItems().size() == 2);
        WaitForAsyncUtils.waitForFxEvents();
        robot.interact(() -> history.getSelectionModel().select(1));
        assertThat(label("resultFile").getText()).isEqualTo("MonthlyReport_F001_2026-10-31.pptx");
        var scroll = robot.lookup("#runScroll").queryAs(ScrollPane.class);
        robot.interact(() -> scroll.setVvalue(1));
        UiTestSupport.screenshot("en-run-history");
    }

    @Test
    void runSeries() throws Exception {
        startDemo();
        var toggle = robot.lookup("#seriesToggle").queryAs(CheckBox.class);
        DatePicker date = robot.lookup("#param-asOfDate").queryAs(DatePicker.class);
        robot.interact(() -> date.getEditor().setText("31.10.2026"));
        robot.interact(() -> toggle.setSelected(true));
        fire("runButton");
        waitFor("#seriesStatus");
        TableView<?> items = robot.lookup("#seriesTable").queryAs(TableView.class);
        assertThat(items.getItems()).hasSize(2);
        robot.interact(() -> items.getSelectionModel().select(1));
        assertThat(label("resultFile").getText()).isEqualTo("MonthlyReport_F002_2026-10-31.pptx");
        var scroll = robot.lookup("#runScroll").queryAs(ScrollPane.class);
        robot.interact(() -> scroll.setVvalue(0.25));
        UiTestSupport.screenshot("en-run-series");
    }

    // ---- Präsentationen ----

    private void startPresentations() throws Exception {
        UiTestSupport.start(prefs, demo().root(), path -> { }, new TestDialogs(), name -> null);
        assertThat(I18n.english()).isTrue();
        robot.clickOn("#nav-presentations");
        WaitForAsyncUtils.waitForFxEvents();
    }

    private void tab(int index) {
        TabPane tabs = robot.lookup(".tab-pane").queryAs(TabPane.class);
        robot.interact(() -> tabs.getSelectionModel().select(index));
    }

    @SuppressWarnings("unchecked")
    private TableView<PresentationModel.Binding> bindings() {
        return robot.lookup("#bindingTable").queryAs(TableView.class);
    }

    private void selectBinding(String shape) {
        robot.interact(() -> bindings().getSelectionModel().select(bindings().getItems().stream()
                .filter(b -> b.shape.equals(shape)).findFirst().orElseThrow()));
    }

    private String previewLabel() {
        return label("previewLabel").getText();
    }

    @Test
    void presentationsGeneralAndShapes() throws Exception {
        startPresentations();
        assertThat(label("editorTitle").getText()).isEqualTo("Fund Monthly Report");
        UiTestSupport.screenshot("en-presentations-general");
        tab(1);
        selectBinding("tbl_key_figures");
        tab(2);
        WaitForAsyncUtils.waitForFxEvents();
        UiTestSupport.screenshot("en-presentations-shapes");
    }

    @Test
    void presentationsBindings() throws Exception {
        startPresentations();
        tab(1);
        selectBinding("chart_performance");
        set("test-asOfDate", "31.10.2026");
        set("test-fundId", "F001");
        fire("testQuery");
        // ein Jahr tägliche Kurse: die Vorschau zeigt die ersten 50 Zeilen
        String rows = tr("Mehr als %d Zeilen (die ersten %d angezeigt)", 50, 50);
        WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS, () -> label("previewInfo").getText().startsWith(rows));
        var scroll = robot.lookup("#bindingScroll").queryAs(ScrollPane.class);
        robot.interact(() -> scroll.setVvalue(1));
        UiTestSupport.screenshot("en-presentations-bindings");
    }

    @Test
    void presentationsPreviewData() throws Exception {
        startPresentations();
        tab(1);
        selectBinding("tbl_key_figures");
        set("test-asOfDate", "31.10.2026");
        set("test-fundId", "F001");
        tab(3);
        String slide1 = tr("Folie %d von %d", 1, 19);
        WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS, () -> previewLabel().equals(slide1));
        robot.interact(() -> robot.lookup("#previewWithData").queryAs(ToggleButton.class).setSelected(true));
        Label info = label("previewDataInfo");
        String withData = tr("Mit Daten: %s · %s", "", "").split(":")[0];
        WaitForAsyncUtils.waitFor(60, TimeUnit.SECONDS, () -> info.getText().startsWith(withData));
        // Ergebnis: Folgefolie, Folie je Anteilsklasse und Anhang
        WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS, () -> previewLabel().equals(tr("Folie %d von %d", 1, 26)));
        fire("previewNext");
        WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS,
                () -> previewLabel().equals(tr("Folie %d von %d", 2, 26)));
        WaitForAsyncUtils.waitForFxEvents();
        UiTestSupport.screenshot("en-presentations-preview-data");
    }

    @Test
    void presentationsPreview() throws Exception {
        startPresentations();
        tab(3);
        String slide1 = tr("Folie %d von %d", 1, 19);
        WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS, () -> previewLabel().equals(slide1));
        WaitForAsyncUtils.waitForFxEvents();
        var hint = robot.lookup("#box-txt_note").queryAs(javafx.scene.shape.Rectangle.class);
        robot.interact(() -> hint.getOnMouseClicked().handle(null));
        fire("previewAction");
        assertThat(bindings().getItems()).extracting(b -> b.shape).contains("txt_note");

        tab(3);
        fire("previewNext");
        WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS,
                () -> previewLabel().equals(tr("Folie %d von %d", 2, 19)));
        WaitForAsyncUtils.waitForFxEvents();
        var table = robot.lookup("#box-tbl_key_figures").queryAs(javafx.scene.shape.Rectangle.class);
        robot.interact(() -> table.getOnMouseClicked().handle(null));
        UiTestSupport.screenshot("en-presentations-preview");
    }

    @Test
    void presentationsPreviewWord() throws Exception {
        startPresentations();
        @SuppressWarnings("unchecked")
        javafx.scene.control.ListView<com.pptupdater.core.workspace.PresentationEntry> list =
                robot.lookup("#presentationEditorList").queryAs(javafx.scene.control.ListView.class);
        robot.interact(() -> list.getSelectionModel().select(list.getItems().stream()
                .filter(e -> e.displayName().endsWith("(Word)")).findFirst().orElseThrow()));
        tab(3);
        WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS, () -> previewLabel().equals(tr("Seite %d von %d", 1, 2)));
        WaitForAsyncUtils.waitForFxEvents();
        var control = robot.lookup("#box-ctl_comment").queryAs(javafx.scene.shape.Rectangle.class);
        robot.interact(() -> control.getOnMouseClicked().handle(null));
        UiTestSupport.screenshot("en-presentations-preview-word");
    }

    @Test
    void presentationsSeries() throws Exception {
        startPresentations();
        fire("series-resolve");
        WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS,
                () -> label("series-info").getText().startsWith(tr("%d Wert(e): %s", 2, "")));
        var scroll = robot.lookup("#generalScroll").queryAs(ScrollPane.class);
        robot.interact(() -> scroll.setVvalue(1));
        UiTestSupport.screenshot("en-presentations-series");
    }

    /** Binding-Editor so scrollen, dass {@code node} oben sichtbar ist. */
    private void scrollTo(javafx.scene.Node node) {
        var scroll = robot.lookup("#bindingScroll").queryAs(ScrollPane.class);
        robot.interact(() -> {
            var content = scroll.getContent();
            var bounds = content.sceneToLocal(node.localToScene(node.getBoundsInLocal()));
            double range = content.getBoundsInLocal().getHeight() - scroll.getViewportBounds().getHeight();
            scroll.setVvalue(Math.max(0, Math.min(1, (bounds.getMinY() - 40) / range)));
        });
        WaitForAsyncUtils.waitForFxEvents();
    }

    @Test
    void queryFileCompletionAndLargeEditor() throws Exception {
        TestDialogs dialogs = new TestDialogs();
        Workspace workspace = demo();
        UiTestSupport.start(prefs, workspace.root(), path -> { }, dialogs, name -> null);
        robot.clickOn("#nav-presentations");
        WaitForAsyncUtils.waitForFxEvents();
        tab(1);
        selectBinding("chart_performance");
        SqlEditor q = robot.lookup("#binding-query").queryAs(SqlEditor.class);

        // Vorschläge
        robot.interact(() -> {
            q.setText("SELECT p. FROM fund_performance p");
            q.requestFocus();
            q.area().moveTo("SELECT p.".length());
        });
        scrollTo(robot.lookup("#binding-queryMode").query());
        WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS, () -> {
            robot.interact(() -> q.showCompletion(true));
            return !q.visibleSuggestions().isEmpty();
        });
        UiTestSupport.screenshotWithPopups("en-sql-completion");
        robot.interact(q::hideCompletion);

        // Abfrage aus Datei
        robot.interact(() -> q.setText("SELECT p.nav_date, p.nav\nFROM fund_performance p\nWHERE p.fund_id = :fundId"));
        dialogs.fileAnswers.add(workspace.root().resolve("presentations/sql/performance.sql"));
        robot.interact(() -> robot.lookup("#binding-queryModeFile").queryAs(ToggleButton.class).fire());
        scrollTo(robot.lookup("#binding-queryMode").query());
        UiTestSupport.screenshot("en-binding-query-file");

        // großes Editorfenster
        var schema = new SchemaCache(id -> () -> List.of(
                new com.pptupdater.core.data.TableInfo("FUND", List.of("FUND_ID", "FUND_NAME", "CURRENCY")),
                new com.pptupdater.core.data.TableInfo("FUND_PERFORMANCE", List.of("FUND_ID", "NAV_DATE", "NAV"))),
                Runnable::run);
        @SuppressWarnings("unchecked")
        javafx.scene.control.Dialog<String>[] dialog = new javafx.scene.control.Dialog[1];
        robot.interact(() -> {
            dialog[0] = SqlEditorWindow.create(robot.listTargetWindows().getFirst(),
                    tr("Abfrage bearbeiten – %s", "sql/performance.sql"), q.getText(), null, schema, "funddata",
                    new AppSettings(prefs));
            dialog[0].show();
        });
        WaitForAsyncUtils.waitForFxEvents();
        UiTestSupport.screenshot("en-sql-editor-window", dialog[0].getDialogPane().getScene());
        robot.interact(() -> dialog[0].close());
    }

    @Test
    void libraryQuery() throws Exception {
        TestDialogs dialogs = new TestDialogs();
        Workspace workspace = demo();
        UiTestSupport.start(prefs, workspace.root(), path -> { }, dialogs, name -> null);
        robot.clickOn("#nav-presentations");
        WaitForAsyncUtils.waitForFxEvents();
        tab(1);
        selectBinding("chart_since_inception");
        var split = robot.lookup("#bindingSplit").queryAs(javafx.scene.control.SplitPane.class);
        var list = (javafx.scene.layout.Region) split.getItems().getFirst();
        robot.interact(() -> {
            list.setMinHeight(0);
            split.setDividerPositions(0);
        });
        WaitForAsyncUtils.waitForFxEvents();
        scrollTo(robot.lookup("#binding-queryMode").query());
        UiTestSupport.screenshot("en-binding-library");
        LibraryModeTest.dialogScreenshots(robot, workspace, "en-");
    }

    @Test
    void libraryPage() throws Exception {
        Workspace workspace = demo();
        UiTestSupport.start(prefs, workspace.root());
        robot.interact(() -> robot.lookup("#nav-library").queryAs(ToggleButton.class).fire());
        WaitForAsyncUtils.waitForFxEvents();
        robot.interact(() -> robot.lookup(".library-view").queryAs(LibraryView.class).select("funds/master-data"));
        assertThat(robot.lookup("#lib-titleEn").queryAs(javafx.scene.control.TextField.class).getText())
                .isEqualTo("Master data of a fund");
        UiTestSupport.screenshot("en-library");
        LibraryViewTest.librariesDialogScreenshot(robot, workspace, "en-");
    }
}
