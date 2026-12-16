package com.pptupdater.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.library.LibraryQuery;
import com.pptupdater.core.library.LocalizedText;
import com.pptupdater.core.workspace.Workspace;
import com.pptupdater.ui.PresentationModel.Binding;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.prefs.Preferences;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testfx.api.FxRobot;
import org.testfx.util.WaitForAsyncUtils;

/** Abfrage-Editor im Modus „Aus Bibliothek“ und „In Bibliothek übernehmen“ (Demo-Arbeitsverzeichnis). */
class LibraryModeTest {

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
        TabPane tabs = robot.lookup(".tab-pane").queryAs(TabPane.class);
        robot.interact(() -> tabs.getSelectionModel().select(1));
    }

    @AfterEach
    void tearDown() throws Exception {
        UiTestSupport.stop(prefs);
    }

    @SuppressWarnings("unchecked")
    private TableView<Binding> bindings() {
        return robot.lookup("#bindingTable").queryAs(TableView.class);
    }

    private void selectBinding(String shape) {
        robot.interact(() -> bindings().getSelectionModel().select(bindings().getItems().stream()
                .filter(b -> b.shape.equals(shape)).findFirst().orElseThrow()));
    }

    private void fire(String id) {
        var button = robot.lookup("#" + id).queryButton();
        robot.interact(button::fire);
    }

    private ToggleButton toggle(String id) {
        return robot.lookup("#" + id).queryAs(ToggleButton.class);
    }

    private String text(String id) {
        return robot.lookup("#" + id).queryAs(TextField.class).getText();
    }

    @SuppressWarnings("unchecked")
    private ComboBox<String> argument(String name) {
        return robot.lookup("#binding-queryArg-" + name).queryAs(ComboBox.class);
    }

    private BindingConfig saved(String shape) throws Exception {
        robot.interact(() -> robot.lookup("#savePresentation").queryButton().fire());
        return workspace.loadPresentation("monatsreport-fonds").config().bindings().stream()
                .filter(b -> b.shape().equals(shape)).findFirst().orElseThrow();
    }

    private void scrollTo(javafx.scene.Node node) {
        var scroll = robot.lookup("#bindingScroll").queryAs(javafx.scene.control.ScrollPane.class);
        robot.interact(() -> {
            var content = scroll.getContent();
            var bounds = content.sceneToLocal(node.localToScene(node.getBoundsInLocal()));
            double range = content.getBoundsInLocal().getHeight() - scroll.getViewportBounds().getHeight();
            scroll.setVvalue(Math.max(0, Math.min(1, (bounds.getMinY() - 40) / range)));
        });
        WaitForAsyncUtils.waitForFxEvents();
    }

    @Test
    void showsLibraryQueryWithArgumentsAndTestsIt() throws Exception {
        selectBinding("chart_seit_beginn");
        assertThat(toggle("binding-queryModeLibrary").isSelected()).isTrue();
        assertThat(text("binding-queryLibrary")).isEqualTo("wertentwicklung/seit-auflage");
        SqlEditor q = robot.lookup("#binding-query").queryAs(SqlEditor.class);
        assertThat(q.isEditable()).isFalse();
        assertThat(q.getText()).startsWith("SELECT nav_date, nav, benchmark FROM fund_performance");
        assertThat(robot.lookup("#binding-queryLibraryInfo").queryAs(Label.class).getText())
                .startsWith("Wertentwicklung seit Auflage – Täglicher Anteilswert")
                .contains("Datenquelle der Bibliothek: fondsdaten");
        assertThat(argument("fonds").getEditor().getText()).isEqualTo(":fundId");
        assertThat(argument("bis").getEditor().getText()).isEqualTo(":stichtag");
        // nur Parameter passenden Typs zur Auswahl
        assertThat(argument("bis").getItems()).containsExactly(":stichtag");
        assertThat(robot.lookup("#binding-queryToLibrary").queryButton().isVisible()).isFalse();
        // Datenquelle aus der Bibliothek in der Tabelle
        assertThat(bindings().getItems().stream().filter(b -> b.shape.equals("chart_seit_beginn")).findFirst()
                .orElseThrow().source).isNull();

        robot.interact(() -> {
            robot.lookup("#test-stichtag").queryAs(TextField.class).setText("31.10.2026");
            robot.lookup("#test-fundId").queryAs(TextField.class).setText("F001");
        });
        fire("testQuery");
        WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS,
                () -> robot.lookup("#previewInfo").queryAs(Label.class).getText().contains("Zeilen"));
        @SuppressWarnings("unchecked")
        TableView<List<Object>> preview = robot.lookup("#queryPreview").queryAs(TableView.class);
        assertThat(preview.getColumns()).extracting(c -> c.getText()).containsExactly("NAV_DATE", "NAV", "BENCHMARK");

        // für den Screenshot die Binding-Liste verkleinern, damit Zuordnung und SQL zu sehen sind
        var split = robot.lookup("#bindingSplit").queryAs(javafx.scene.control.SplitPane.class);
        var list = (javafx.scene.layout.Region) split.getItems().getFirst();
        robot.interact(() -> {
            list.setMinHeight(0);
            split.setDividerPositions(0);
        });
        WaitForAsyncUtils.waitForFxEvents();
        scrollTo(robot.lookup("#binding-queryMode").query());
        UiTestSupport.screenshot("binding-library");
        robot.interact(() -> {
            list.setMinHeight(200);
            split.setDividerPositions(0.45);
        });

        // feste Werte statt Parameter; leer = gleichnamiger Parameter bzw. Standardwert
        robot.interact(() -> {
            argument("fonds").getEditor().setText("F002");
            argument("bis").getEditor().setText("");
        });
        assertThat(argument("bis").getPromptText()).isEqualTo("Wert oder :Parameter angeben");
        assertThat(argument("bis").getPseudoClassStates()).anyMatch(p -> p.getPseudoClassName().equals("danger"));
        var config = saved("chart_seit_beginn");
        assertThat(config.libraryQuery()).isEqualTo("wertentwicklung/seit-auflage");
        assertThat(config.arguments()).containsExactly(Map.entry("fonds", "F002"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void offersDescribedColumnsWithoutTestAndHintsAtUnknownOnes() throws Exception {
        selectBinding("tbl_positionen");
        // @column der Bibliotheks-Abfrage: Spalten stehen ohne „Abfrage testen“ zur Auswahl
        assertThat(robot.lookup("#binding-columns-fromQuery").queryButton().isDisabled()).isFalse();
        ComboBox<String> first = robot.lookup("#binding-columns-name-0").queryAs(ComboBox.class);
        assertThat(first.getItems()).contains("asset_class", "position", "isin", "weight", "market_value", "esg");
        // ein Binding ohne Bibliotheks-Abfrage übernimmt die Vorschläge nicht
        selectBinding("tbl_kennzahlen");
        assertThat(robot.lookup("#binding-columns-fromQuery").queryButton().isDisabled()).isTrue();

        selectBinding("tbl_positionen");
        robot.interact(() -> robot.lookup("#binding-columns-name-2").queryAs(ComboBox.class).setValue("isni"));
        fire("checkPresentation");
        assertThat(robot.lookup("#presentationBanner").queryAs(Label.class).getText())
                .startsWith("Keine Probleme gefunden. Hinweise:")
                .contains("Binding 'tbl_positionen': Spalte 'isni' ist in der Bibliotheks-Abfrage "
                        + "'bibliothek:fonds/positionen' nicht beschrieben");
    }

    @Test
    void picksQueryFromLibraryAndKeepsInlineQuery() throws Exception {
        selectBinding("tbl_kennzahlen");
        SqlEditor q = robot.lookup("#binding-query").queryAs(SqlEditor.class);
        String inline = q.getText();

        // abgebrochen: bleibt bei „Abfrage hier“
        robot.interact(toggle("binding-queryModeLibrary")::fire);
        assertThat(toggle("binding-queryModeInline").isSelected()).isTrue();
        assertThat(dialogs.questions).contains("Abfrage aus der Bibliothek wählen | ");

        dialogs.libraryAnswers.add("fonds/kennzahlen");
        robot.interact(toggle("binding-queryModeLibrary")::fire);
        assertThat(toggle("binding-queryModeLibrary").isSelected()).isTrue();
        assertThat(text("binding-queryLibrary")).isEqualTo("fonds/kennzahlen");
        assertThat(argument("fundId").getPromptText()).isEqualTo("automatisch: :fundId");
        assertThat(q.getText()).contains("FROM fund_kpi");

        // zurück zu „Abfrage hier“ bringt die eigene Abfrage wieder
        robot.interact(toggle("binding-queryModeInline")::fire);
        assertThat(q.getText()).isEqualTo(inline);
        assertThat(q.isEditable()).isTrue();
        robot.interact(toggle("binding-queryModeLibrary")::fire);
        assertThat(text("binding-queryLibrary")).isEqualTo("fonds/kennzahlen");

        var config = saved("tbl_kennzahlen");
        assertThat(config.libraryQuery()).isEqualTo("fonds/kennzahlen");
        assertThat(config.query()).isNull();
        assertThat(config.arguments()).isEmpty();

        // andere Abfrage wählen; „Abfrage hier“ übernimmt dann deren SQL zum Anpassen
        selectBinding("tbl_kennzahlen");
        dialogs.libraryAnswers.add("bibliothek:fonds/stammdaten");
        fire("binding-queryLibraryPick");
        assertThat(text("binding-queryLibrary")).isEqualTo("fonds/stammdaten");
        robot.interact(toggle("binding-queryModeInline")::fire);
        assertThat(q.getText()).startsWith("SELECT fund_name");

        // unbekannte Referenz: Meldung statt Abfrage
        robot.interact(toggle("binding-queryModeLibrary")::fire);
        robot.interact(() -> robot.lookup("#binding-queryLibrary").queryAs(TextField.class).setText("gibt/es-nicht"));
        assertThat(robot.lookup("#binding-queryLibraryInfo").queryAs(Label.class).getText())
                .isEqualTo("Abfrage 'gibt/es-nicht' nicht in der Bibliothek gefunden");
        assertThat(q.getText()).isEmpty();
    }

    @Test
    void adoptsInlineQueryIntoLibrary() throws Exception {
        selectBinding("tbl_kennzahlen");
        assertThat(robot.lookup("#binding-queryToLibrary").queryButton().isVisible()).isTrue();

        // abgebrochen: nichts passiert
        fire("binding-queryToLibrary");
        assertThat(dialogs.questions).contains("In Bibliothek übernehmen | bibliothek:tbl_kennzahlen "
                + "[fundId STRING, stichtag DATE]");
        assertThat(toggle("binding-queryModeInline").isSelected()).isTrue();

        // ohne Titel: der Dialog meldet es
        dialogs.adoptAnswer = d -> d;
        fire("binding-queryToLibrary");
        assertThat(dialogs.adoptProblems).contains("'@title.de' fehlt (Titel auf Deutsch)");

        // vorhandene ID wird abgelehnt
        dialogs.adoptAnswer = d -> new LibraryQuery(d.library(), "fonds/kennzahlen", null,
                new LocalizedText("Kennzahlen", "Key figures"), null, d.source(), null, d.parameters(), null, d.sql());
        fire("binding-queryToLibrary");
        assertThat(dialogs.adoptProblems).containsExactly("Die Abfrage bibliothek:fonds/kennzahlen gibt es schon");

        dialogs.adoptAnswer = d -> new LibraryQuery(d.library(), "eigene/kennzahlen", null,
                new LocalizedText("Kennzahlen (Tabelle)", "Key figures (table)"),
                new LocalizedText("Für die Kennzahlentabelle", "For the key figure table"), d.source(),
                List.of("kennzahlen"), d.parameters(), null, d.sql());
        fire("binding-queryToLibrary");
        assertThat(dialogs.adoptProblems).isEmpty();
        Path file = workspace.root().resolve("bibliothek/eigene/kennzahlen.sql");
        assertThat(file).exists();
        assertThat(Files.readString(file)).startsWith("-- @title.de  Kennzahlen (Tabelle)\n")
                .contains("-- @source    fondsdaten", "-- @param  fundId    string",
                        "SELECT label, value_month, value_ytd FROM fund_kpi");
        assertThat(toggle("binding-queryModeLibrary").isSelected()).isTrue();
        assertThat(text("binding-queryLibrary")).isEqualTo("eigene/kennzahlen");
        assertThat(robot.lookup("#binding-queryLibraryInfo").queryAs(Label.class).getText())
                .startsWith("Kennzahlen (Tabelle) – Für die Kennzahlentabelle");

        var config = saved("tbl_kennzahlen");
        assertThat(config.libraryQuery()).isEqualTo("eigene/kennzahlen");
        assertThat(config.query()).isNull();
        assertThat(new com.pptupdater.core.config.ConfigValidator().validate(
                workspace.loadPresentation("monatsreport-fonds").config(), workspace.loadDataSources())).isEmpty();
    }

    @Test
    void pickerAndAdoptDialogs() throws Exception {
        dialogScreenshots(robot, workspace, "");
    }

    /** Auswahl- und Übernehmen-Dialog prüfen und als Screenshot ablegen ({@code prefix} "en-" für Englisch). */
    @SuppressWarnings("unchecked")
    static void dialogScreenshots(FxRobot robot, Workspace workspace, String prefix) throws Exception {
        var library = workspace.loadDataSources().library();
        var window = robot.listTargetWindows().getFirst();
        javafx.scene.control.Dialog<LibraryQuery>[] dialog = new javafx.scene.control.Dialog[1];
        robot.interact(() -> {
            dialog[0] = LibraryDialogs.pickDialog(window, library.all(), library.find("fonds/kennzahlen").query());
            dialog[0].show();
        });
        WaitForAsyncUtils.waitForFxEvents();
        var scene = dialog[0].getDialogPane().getScene();
        var list = (javafx.scene.control.ListView<LibraryQuery>) scene.lookup("#libraryPickerList");
        assertThat(list.getItems()).hasSize(27);
        assertThat(list.getSelectionModel().getSelectedItem().id()).isEqualTo("fonds/kennzahlen");
        UiTestSupport.screenshot(prefix + "library-picker", scene);
        // Suche über Titel, Beschreibung und Schlagworte (beide Sprachen)
        robot.interact(() -> ((TextField) scene.lookup("#libraryPickerSearch")).setText("chart anleihen"));
        assertThat(list.getItems()).extracting(LibraryQuery::id).containsExactly("anleihen/aufteilung");
        robot.interact(() -> dialog[0].close());

        var sql = "SELECT label, value_month, value_ytd FROM fund_kpi WHERE fund_id = :fundId AND as_of = :stichtag";
        var draft = new LibraryQuery("bibliothek", "eigene/kennzahlen", null,
                new LocalizedText("Kennzahlen (Tabelle)", "Key figures (table)"),
                new LocalizedText("Kennzahlen zum Stichtag für die Tabelle im Monatsreport.",
                        "Key figures as of the reporting date for the monthly report table."), "fondsdaten",
                List.of("kennzahlen"), List.of(
                new com.pptupdater.core.library.LibraryParameter("fundId",
                        com.pptupdater.core.config.ParameterType.STRING, null, new LocalizedText("Fonds-ID", "Fund ID")),
                new com.pptupdater.core.library.LibraryParameter("stichtag",
                        com.pptupdater.core.config.ParameterType.DATE, null, LocalizedText.EMPTY)), null, sql);
        var adoption = new LibraryAdoption(draft, List.of("bibliothek"), library);
        robot.interact(() -> {
            dialog[0] = LibraryDialogs.adoptDialog(window, adoption);
            dialog[0].show();
        });
        WaitForAsyncUtils.waitForFxEvents();
        var adoptScene = dialog[0].getDialogPane().getScene();
        UiTestSupport.screenshot(prefix + "library-adopt", adoptScene);
        // vorhandene ID: der Dialog bleibt offen und nennt den Grund
        robot.interact(() -> ((TextField) adoptScene.lookup("#adoptId")).setText("fonds/kennzahlen"));
        var ok = dialog[0].getDialogPane().getButtonTypes().getFirst();
        robot.interact(() -> ((javafx.scene.control.Button) dialog[0].getDialogPane().lookupButton(ok)).fire());
        assertThat(dialog[0].isShowing()).isTrue();
        assertThat(((Label) adoptScene.lookup("#adoptProblems")).getText()).contains("bibliothek:fonds/kennzahlen");
        robot.interact(() -> ((TextField) adoptScene.lookup("#adoptId")).setText("eigene/kennzahlen"));
        robot.interact(() -> ((javafx.scene.control.Button) dialog[0].getDialogPane().lookupButton(ok)).fire());
        assertThat(dialog[0].isShowing()).isFalse();
        assertThat(dialog[0].getResult().file()).isEqualTo(workspace.root().resolve("bibliothek/eigene/kennzahlen.sql"));
        assertThat(dialog[0].getResult().parameters().get(1).description().isEmpty()).isTrue();
    }
}
