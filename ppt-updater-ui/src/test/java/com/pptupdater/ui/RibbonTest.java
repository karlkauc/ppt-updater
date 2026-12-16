package com.pptupdater.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.pptupdater.core.workspace.Workspace;
import java.nio.file.Path;
import java.util.prefs.Preferences;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testfx.api.FxRobot;
import org.testfx.util.WaitForAsyncUtils;

/** Menüband, Schnellzugriff und Statusleiste. */
class RibbonTest {

    @TempDir
    Path dir;

    private final Preferences prefs = UiTestSupport.freshPreferences();
    private final FxRobot robot = new FxRobot();
    private Workspace workspace;

    @BeforeEach
    void setUp() throws Exception {
        workspace = DemoWorkspace.create(dir.resolve("Demo"));
        UiTestSupport.start(prefs, workspace.root());
    }

    @AfterEach
    void tearDown() throws Exception {
        UiTestSupport.stop(prefs);
    }

    private MainView main() {
        return robot.lookup(".main-view").queryAs(MainView.class);
    }

    private java.util.List<String> groups() {
        WaitForAsyncUtils.waitForFxEvents();
        return main().ribbon().visibleGroups().stream().map(RibbonGroup::title).toList();
    }

    @Test
    void showsGroupsOfSelectedTab() {
        assertThat(groups()).containsExactly("Erzeugen", "Ergebnis", "Ordner", "Einrichten");
        robot.clickOn("#nav-presentations");
        assertThat(groups()).containsExactly("Präsentation", "Speichern", "Prüfen");
        robot.clickOn("#nav-datasources");
        assertThat(groups()).containsExactly("Datenquelle", "Speichern", "Verbindung");
        robot.clickOn("#ribbon-view");
        assertThat(groups()).containsExactly("Design", "Menüband", "Seiten");
        // Ansicht wechselt nicht die Seite
        assertThat(main().current()).isEqualTo(MainView.Page.DATASOURCES);
        robot.clickOn("#ribbon-help");
        assertThat(groups()).containsExactly("Hilfe", "Support");
    }

    @Test
    void contextualTabForBindings() throws Exception {
        robot.clickOn("#nav-presentations");
        TabPane tabs = robot.lookup(".presentations-view .tab-pane").queryAs(TabPane.class);
        assertThat(robot.lookup("#ribbon-bindingtools").tryQuery()).isEmpty();

        robot.interact(() -> tabs.getSelectionModel().select(1));
        assertThat(robot.lookup("#ribbon-bindingtools").tryQuery()).isPresent();
        robot.clickOn("#ribbon-bindingtools");
        assertThat(groups()).containsExactly("Binding", "Abfrage", "Anlegen aus");
        UiTestSupport.screenshot("ribbon-contextual");

        TableView<?> bindings = robot.lookup("#bindingTable").queryAs(TableView.class);
        int before = bindings.getItems().size();
        robot.clickOn("#ctx-addBinding");
        assertThat(bindings.getItems()).hasSize(before + 1);
        assertThat(robot.lookup("#statusText").queryAs(javafx.scene.control.Label.class).getText())
                .isEqualTo("Ungespeicherte Änderungen");

        // anderer Reiter: kontextbezogene Registerkarte verschwindet, Menüband zeigt wieder die Seite
        robot.interact(() -> tabs.getSelectionModel().select(0));
        assertThat(robot.lookup("#ribbon-bindingtools").tryQuery()).isEmpty();
        assertThat(main().ribbon().selectedProperty().get()).isEqualTo("nav-presentations");
        robot.clickOn("#discardPresentation");
    }

    @Test
    void collapsesWithCtrlF1AndRemembers() {
        var body = robot.lookup("#ribbonBody").query();
        assertThat(body.isVisible()).isTrue();
        robot.push(KeyCode.SHORTCUT, KeyCode.F1);
        assertThat(body.isVisible()).isFalse();
        assertThat(new AppSettings(prefs).ribbonCollapsed()).isTrue();

        // Klick auf Registerkarte klappt vorübergehend auf, Klick in den Inhalt wieder zu
        robot.clickOn("#nav-run");
        assertThat(body.isVisible()).isTrue();
        robot.clickOn("#presentationTitle");
        assertThat(body.isVisible()).isFalse();

        robot.push(KeyCode.SHORTCUT, KeyCode.F1);
        assertThat(body.isVisible()).isTrue();
        assertThat(new AppSettings(prefs).ribbonCollapsed()).isFalse();
    }

    @Test
    void quickAccessSavesCurrentPage() throws Exception {
        robot.clickOn("#nav-datasources");
        TextField description = robot.lookup("#ds-description").queryAs(TextField.class);
        robot.interact(() -> description.setText("Über Schnellzugriff"));
        assertThat(robot.lookup("#statusText").queryAs(javafx.scene.control.Label.class).getText())
                .isEqualTo("Ungespeicherte Änderungen");
        robot.clickOn("#qat-save");
        assertThat(workspace.loadDataSources().find("fondsdaten").orElseThrow().description())
                .isEqualTo("Über Schnellzugriff");
        assertThat(robot.lookup("#statusText").queryAs(javafx.scene.control.Label.class).getText())
                .isEqualTo("Bereit");
        assertThat(robot.lookup("#statusDetail").queryAs(javafx.scene.control.Label.class).getText())
                .isEqualTo("fondsdaten");
    }
}
