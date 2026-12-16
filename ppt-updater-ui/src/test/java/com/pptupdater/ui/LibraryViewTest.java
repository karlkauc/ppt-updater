package com.pptupdater.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.config.ParameterType;
import com.pptupdater.core.library.LibrariesConfig;
import com.pptupdater.core.library.LibraryConfig;
import com.pptupdater.core.workspace.Workspace;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.prefs.Preferences;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.input.KeyCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testfx.api.FxRobot;
import org.testfx.util.WaitForAsyncUtils;

/** Seite „Bibliothek“ gegen das Demo-Arbeitsverzeichnis. */
class LibraryViewTest {

    @TempDir
    Path dir;

    private final Preferences prefs = UiTestSupport.freshPreferences();
    private final FxRobot robot = new FxRobot();
    private final TestDialogs dialogs = new TestDialogs();
    private Workspace workspace;
    private Path libDir;

    @BeforeEach
    void setUp() throws Exception {
        workspace = DemoWorkspace.create(dir.resolve("Demo"));
        libDir = workspace.root().resolve(Workspace.LIBRARY_DIR);
        UiTestSupport.start(prefs, workspace.root(), path -> { }, dialogs, name -> null);
        robot.press(KeyCode.SHORTCUT, KeyCode.DIGIT5).release(KeyCode.DIGIT5, KeyCode.SHORTCUT);
        WaitForAsyncUtils.waitForFxEvents();
    }

    @AfterEach
    void tearDown() throws Exception {
        UiTestSupport.stop(prefs);
    }

    private LibraryView view() {
        return robot.lookup(".library-view").queryAs(LibraryView.class);
    }

    private void open(String ref) {
        robot.interact(() -> view().select(ref));
    }

    private void fire(String id) {
        var button = robot.lookup("#" + id).queryButton();
        robot.interact(button::fire);
    }

    private TextField field(String id) {
        return robot.lookup("#" + id).queryAs(TextField.class);
    }

    private void set(String id, String text) {
        var node = robot.lookup("#" + id).query();
        robot.interact(() -> {
            if (node instanceof ComboBox<?> c) {
                c.getEditor().setText(text);
            } else if (node instanceof SqlEditor e) {
                e.setText(text);
            } else {
                ((javafx.scene.control.TextInputControl) node).setText(text);
            }
        });
    }

    @SuppressWarnings("unchecked")
    private ComboBox<ParameterType> type(String id) {
        return robot.lookup("#" + id).queryAs(ComboBox.class);
    }

    @SuppressWarnings("unchecked")
    private TreeView<LibraryView.Item> tree() {
        return robot.lookup("#libraryTree").queryAs(TreeView.class);
    }

    /** Alle Abfragen im Baum (Referenzen). */
    private List<String> treeRefs() {
        List<String> refs = new ArrayList<>();
        collect(tree().getRoot(), refs);
        return refs;
    }

    private static void collect(TreeItem<LibraryView.Item> item, List<String> refs) {
        if (item.getValue() != null && item.getValue().query() != null) {
            refs.add(item.getValue().query().ref());
        }
        item.getChildren().forEach(c -> collect(c, refs));
    }

    /** Seite bis zum Ende scrollen (Test, Verwendungen). */
    private void scrollToBottom() {
        var scroll = robot.lookup(".library-view .scroll-pane").queryAllAs(javafx.scene.control.ScrollPane.class)
                .stream().filter(s -> s.getContent() != null && s.getContent().getStyleClass().contains("page"))
                .findFirst().orElseThrow();
        robot.interact(() -> scroll.setVvalue(1));
        WaitForAsyncUtils.waitForFxEvents();
    }

    private void runTest() {
        fire("testLibraryQuery");
        WaitForAsyncUtils.waitForFxEvents();
        try {
            WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS, () -> robot.lookup("#libraryPreviewInfo")
                    .queryAs(Label.class).getText().contains("Zeile"));
        } catch (java.util.concurrent.TimeoutException e) {
            throw new AssertionError(robot.lookup("#libraryPreviewInfo").queryAs(Label.class).getText(), e);
        }
    }

    @Test
    void showsQueryTestsAndSavesChanges() throws Exception {
        assertThat(robot.lookup("#nav-library").queryAs(ToggleButton.class).isSelected()).isTrue();
        assertThat(treeRefs()).hasSize(27).contains("bibliothek:fonds/stammdaten", "bibliothek:anleihen/aufteilung");

        // Auswahl im Baum zeigt die Abfrage
        TreeItem<LibraryView.Item> stammdaten = find(tree().getRoot(), "bibliothek:fonds/stammdaten");
        robot.interact(() -> tree().getSelectionModel().select(stammdaten));
        assertThat(view().current().id()).isEqualTo("fonds/stammdaten");
        assertThat(field("lib-titleDe").getText()).isEqualTo("Stammdaten eines Fonds");
        assertThat(field("lib-titleEn").getText()).isEqualTo("Master data of a fund");
        assertThat(type("lib-param-type-fundId").getValue()).isEqualTo(ParameterType.STRING);
        assertThat(field("lib-column-name-1").getText()).isEqualTo("currency");
        @SuppressWarnings("unchecked")
        ListView<Workspace.LibraryUsage> usages = robot.lookup("#libraryUsages").queryAs(ListView.class);
        assertThat(usages.getItems()).extracting(Workspace.LibraryUsage::shape)
                .containsExactly("txt_fondsname", "txt_fusszeile", "Bericht", "document");
        UiTestSupport.screenshot("library");

        // neuer Parameter aus dem SQL, Typ nach dem Namen vorgeschlagen
        set("lib-sql", "SELECT fund_name, currency FROM fund WHERE fund_id = :fundId AND :stichtag IS NOT NULL");
        assertThat(type("lib-param-type-stichtag").getValue()).isEqualTo(ParameterType.DATE);
        set("lib-param-de-stichtag", "Stichtag");
        set("lib-descEn", "Name and currency of a fund.");
        assertThat(view().isDirty()).isTrue();

        set("libtest-fundId", "F001");
        set("libtest-stichtag", "31.10.2026");
        runTest();
        @SuppressWarnings("unchecked")
        TableView<List<Object>> preview = robot.lookup("#libraryPreview").queryAs(TableView.class);
        assertThat(preview.getColumns()).extracting(c -> c.getText()).containsExactly("FUND_NAME", "CURRENCY");
        // vorhandene Spalten werden nicht doppelt übernommen (Groß-/Kleinschreibung egal)
        fire("adoptLibraryColumns");
        assertThat(robot.lookup("#lib-column-name-2").tryQuery()).isEmpty();
        scrollToBottom();
        UiTestSupport.screenshot("library-test");

        robot.press(KeyCode.SHORTCUT, KeyCode.S).release(KeyCode.S, KeyCode.SHORTCUT);
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(view().isDirty()).isFalse();
        String text = Files.readString(libDir.resolve("fonds/stammdaten.sql"));
        assertThat(text).contains("Name and currency of a fund.").contains("stichtag").contains("Stichtag")
                .contains(":stichtag IS NOT NULL");
        assertThat(UiTestSupport.toasts(robot)).contains("Gespeichert.");

        // ungespeicherte Änderung und Wechsel: Rückfrage, „Nicht speichern“ verwirft
        set("lib-titleDe", "Geändert");
        open("fonds/kennzahlen");
        assertThat(dialogs.questions).anyMatch(q -> q.startsWith("Möchten Sie die Änderungen an „bibliothek:fonds/"
                + "stammdaten“ speichern?"));
        assertThat(view().current().id()).isEqualTo("fonds/kennzahlen");
        assertThat(Files.readString(libDir.resolve("fonds/stammdaten.sql"))).doesNotContain("Geändert");
    }

    private static TreeItem<LibraryView.Item> find(TreeItem<LibraryView.Item> item, String ref) {
        if (item.getValue() != null && item.getValue().query() != null && item.getValue().query().ref().equals(ref)) {
            return item;
        }
        for (TreeItem<LibraryView.Item> c : item.getChildren()) {
            TreeItem<LibraryView.Item> found = find(c, ref);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    @Test
    void createsRenamesAndDeletesQuery() throws Exception {
        dialogs.textAnswers.add("eigene/fondsliste");
        fire("newLibraryQuery");
        assertThat(view().current().ref()).isEqualTo("bibliothek:eigene/fondsliste");
        assertThat(treeRefs()).contains("bibliothek:eigene/fondsliste");
        set("lib-titleDe", "Fondsliste");
        set("lib-titleEn", "Fund list");
        set("lib-source", "fondsdaten");
        set("lib-sql", "SELECT fund_id, fund_name FROM fund ORDER BY fund_id");
        runTest();
        fire("adoptLibraryColumns");
        assertThat(field("lib-column-name-0").getText()).isEqualTo("FUND_ID");
        assertThat(field("lib-column-name-1").getText()).isEqualTo("FUND_NAME");
        fire("saveLibraryQuery");
        Path file = libDir.resolve("eigene/fondsliste.sql");
        assertThat(Files.readString(file)).contains("@title.en").contains("Fund list").contains("FUND_NAME");
        assertThat(robot.lookup("#libraryBanner").queryAs(Label.class).getText()).contains("Beschreibung");

        // schon vorhandene ID wird abgelehnt
        dialogs.textAnswers.add("fonds/stammdaten");
        fire("renameLibraryQuery");
        assertThat(robot.lookup("#libraryBanner").queryAs(Label.class).getText())
                .contains("bibliothek:fonds/stammdaten");
        assertThat(file).exists();

        dialogs.textAnswers.add("eigene/fonds-liste");
        fire("renameLibraryQuery");
        assertThat(file).doesNotExist();
        assertThat(libDir.resolve("eigene/fonds-liste.sql")).exists();
        assertThat(view().current().id()).isEqualTo("eigene/fonds-liste");

        fire("deleteLibraryQuery");
        assertThat(libDir.resolve("eigene")).doesNotExist();
        assertThat(view().current()).isNull();
        assertThat(treeRefs()).hasSize(27);
    }

    @Test
    void renamesReferencesAndRefusesToDeleteUsedQuery() throws Exception {
        open("fonds/stammdaten");
        dialogs.textAnswers.add("fonds/basis");
        fire("renameLibraryQuery");
        assertThat(dialogs.questions).anyMatch(q -> q.startsWith("Abfrage umbenennen? | bibliothek:fonds/stammdaten "
                + "wird in 3 Präsentationen verwendet"));
        assertThat(libDir.resolve("fonds/basis.sql")).exists();
        assertThat(libDir.resolve("fonds/stammdaten.sql")).doesNotExist();
        var bindings = workspace.loadPresentation("monatsreport-fonds").config().bindings();
        assertThat(bindings.stream().filter(b -> b.shape().startsWith("txt_fond")).map(BindingConfig::libraryQuery))
                .containsOnly("fonds/basis");

        fire("deleteLibraryQuery");
        assertThat(dialogs.questions).anyMatch(q -> q.startsWith("Abfrage wird noch verwendet"));
        assertThat(libDir.resolve("fonds/basis.sql")).exists();
    }

    @Test
    void jumpsBetweenPresentationAndLibrary() throws Exception {
        robot.interact(() -> robot.lookup("#nav-presentations").queryAs(ToggleButton.class).fire());
        TabPane tabs = robot.lookup(".tab-pane").queryAs(TabPane.class);
        robot.interact(() -> tabs.getSelectionModel().select(1));
        @SuppressWarnings("unchecked")
        TableView<PresentationModel.Binding> bindings = robot.lookup("#bindingTable").queryAs(TableView.class);
        robot.interact(() -> bindings.getSelectionModel().select(bindings.getItems().stream()
                .filter(b -> b.shape.equals("txt_fondsname")).findFirst().orElseThrow()));
        fire("binding-queryLibraryOpen");
        assertThat(robot.lookup("#nav-library").queryAs(ToggleButton.class).isSelected()).isTrue();
        assertThat(view().current().ref()).isEqualTo("bibliothek:fonds/stammdaten");

        @SuppressWarnings("unchecked")
        ListView<Workspace.LibraryUsage> usages = robot.lookup("#libraryUsages").queryAs(ListView.class);
        robot.interact(() -> {
            usages.getSelectionModel().select(1);
            usages.requestFocus();
        });
        robot.type(KeyCode.ENTER);
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(robot.lookup("#nav-presentations").queryAs(ToggleButton.class).isSelected()).isTrue();
        @SuppressWarnings("unchecked")
        TableView<PresentationModel.Binding> after = robot.lookup("#bindingTable").queryAs(TableView.class);
        assertThat(after.getSelectionModel().getSelectedItem().shape).isEqualTo("txt_fusszeile");
    }

    @Test
    void managesLibrariesAndCopiesFromReadOnlyLibrary() throws Exception {
        Path central = workspace.root().resolve("zentral");
        Files.createDirectories(central.resolve("fonds"));
        Files.writeString(central.resolve("fonds/waehrung.sql"), """
                -- @title.de  Fondswährung
                -- @title.en  Fund currency
                -- @desc.de   Währung eines Fonds.
                -- @desc.en   Currency of a fund.
                -- @source    fondsdaten
                -- @param fundId string Fonds-ID | Fund ID
                SELECT currency FROM fund WHERE fund_id = :fundId
                """);
        dialogs.librariesAnswer = c -> new LibrariesConfig(List.of(
                new LibraryConfig("zentral", "zentral", true, "Zentrale Abfragen"), c.libraries().getFirst()));
        fire("manageLibraries");
        assertThat(dialogs.questions).contains("Bibliotheken verwalten | [bibliothek]");
        assertThat(workspace.loadLibraries().libraries()).extracting(LibraryConfig::id)
                .containsExactly("zentral", "bibliothek");
        assertThat(treeRefs()).hasSize(28).first().isEqualTo("zentral:fonds/waehrung");

        open("fonds/waehrung");
        assertThat(robot.lookup("#libraryReadOnly").query().isVisible()).isTrue();
        assertThat(field("lib-titleDe").isEditable()).isFalse();
        assertThat(robot.lookup("#renameLibraryQuery").queryButton().isDisabled()).isTrue();
        assertThat(robot.lookup("#deleteLibraryQuery").queryButton().isDisabled()).isTrue();

        dialogs.textAnswers.add("fonds/waehrung");
        fire("duplicateLibraryQuery");
        assertThat(view().current().ref()).isEqualTo("bibliothek:fonds/waehrung");
        assertThat(libDir.resolve("fonds/waehrung.sql")).exists();
        assertThat(field("lib-titleDe").isEditable()).isTrue();
        // die zentrale Abfrage verdeckt die Kopie bei der kurzen Referenz
        assertThat(workspace.loadDataSources().library().find("fonds/waehrung").query().library())
                .isEqualTo("zentral");
        librariesDialogScreenshot(robot, workspace, "");
    }

    /** Dialog „Bibliotheken verwalten“ prüfen und als Screenshot ablegen ({@code prefix} "en-" für Englisch). */
    @SuppressWarnings("unchecked")
    static void librariesDialogScreenshot(FxRobot robot, Workspace workspace, String prefix) throws Exception {
        var window = robot.listTargetWindows().getFirst();
        var config = new LibrariesConfig(List.of(
                new LibraryConfig("firma", "\\\\server\\ppt\\bibliothek", true, "Zentrale Abfragen"),
                new LibraryConfig("bibliothek", "bibliothek", false, null)));
        javafx.scene.control.Dialog<LibrariesConfig>[] dialog = new javafx.scene.control.Dialog[1];
        robot.interact(() -> {
            dialog[0] = LibraryDialogs.librariesDialog(window, config, workspace.root());
            dialog[0].show();
        });
        WaitForAsyncUtils.waitForFxEvents();
        var scene = dialog[0].getDialogPane().getScene();
        assertThat(((TextField) scene.lookup("#library-path-0")).getText()).isEqualTo("\\\\server\\ppt\\bibliothek");
        UiTestSupport.screenshot(prefix + "library-manage", scene);
        // doppelte ID: der Dialog bleibt offen und nennt den Grund
        robot.interact(() -> ((TextField) scene.lookup("#library-id-1")).setText("firma"));
        var ok = dialog[0].getDialogPane().getButtonTypes().getFirst();
        robot.interact(() -> ((javafx.scene.control.Button) dialog[0].getDialogPane().lookupButton(ok)).fire());
        assertThat(dialog[0].isShowing()).isTrue();
        assertThat(((Label) scene.lookup("#librariesProblems")).getText()).contains("firma");
        robot.interact(() -> ((javafx.scene.control.Button) scene.lookup("#library-remove-1")).fire());
        robot.interact(() -> ((javafx.scene.control.Button) dialog[0].getDialogPane().lookupButton(ok)).fire());
        assertThat(dialog[0].isShowing()).isFalse();
        assertThat(dialog[0].getResult().libraries()).extracting(LibraryConfig::id).containsExactly("firma");
    }
}
