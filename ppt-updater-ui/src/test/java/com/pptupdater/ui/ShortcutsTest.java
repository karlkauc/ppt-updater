package com.pptupdater.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.util.prefs.Preferences;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.input.KeyCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testfx.api.FxRobot;
import org.testfx.util.WaitForAsyncUtils;

/** Tastenkürzel, Toasts und gemerkter Fensterzustand im laufenden Programm. */
class ShortcutsTest {

    @TempDir
    Path dir;

    private final Preferences prefs = UiTestSupport.freshPreferences();
    private final FxRobot robot = new FxRobot();
    private com.pptupdater.core.workspace.Workspace workspace;

    @BeforeEach
    void setUp() throws Exception {
        workspace = DemoWorkspace.create(dir.resolve("Demo"));
        UiTestSupport.start(prefs, workspace.root());
    }

    @AfterEach
    void tearDown() throws Exception {
        UiTestSupport.stop(prefs);
    }

    private boolean selected(String nav) {
        return robot.lookup("#nav-" + nav).queryAs(ToggleButton.class).isSelected();
    }

    @Test
    void switchesPagesWithCtrlNumber() {
        robot.push(KeyCode.SHORTCUT, KeyCode.DIGIT3);
        assertThat(selected("datasources")).isTrue();
        robot.push(KeyCode.SHORTCUT, KeyCode.DIGIT2);
        assertThat(selected("presentations")).isTrue();
        robot.push(KeyCode.SHORTCUT, KeyCode.DIGIT1);
        assertThat(selected("run")).isTrue();
    }

    @Test
    void savesWithCtrlSAndShowsToast() throws Exception {
        robot.push(KeyCode.SHORTCUT, KeyCode.DIGIT3);
        TextField description = robot.lookup("#ds-description").queryAs(TextField.class);
        robot.interact(() -> description.setText("Geändert per Tastatur"));
        robot.push(KeyCode.SHORTCUT, KeyCode.S);

        assertThat(workspace.loadDataSources().find("fondsdaten").orElseThrow().description())
                .isEqualTo("Geändert per Tastatur");
        assertThat(UiTestSupport.toasts(robot)).contains("Gespeichert.");
        UiTestSupport.screenshot("toast");
    }

    @Test
    void runsWithCtrlEnter() throws Exception {
        TextField fund = robot.lookup("#param-fundId").queryAs(TextField.class);
        robot.interact(() -> fund.setText("F002"));
        robot.push(KeyCode.SHORTCUT, KeyCode.ENTER);
        WaitForAsyncUtils.waitFor(60, TimeUnit.SECONDS, () -> robot.lookup("#resultStatus").tryQuery().isPresent());
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(robot.lookup("#resultStatus").queryAs(Label.class).getText()).isEqualTo("Präsentation erzeugt");
    }

    @Test
    void officeShortcutsOnDataSources() {
        robot.push(KeyCode.SHORTCUT, KeyCode.DIGIT3);
        var list = robot.lookup("#dataSourceList").queryListView();
        int before = list.getItems().size();

        robot.push(KeyCode.SHORTCUT, KeyCode.N);
        assertThat(list.getItems()).hasSize(before + 1);
        robot.push(KeyCode.SHORTCUT, KeyCode.D);
        assertThat(list.getItems()).hasSize(before + 2);

        // Entf in der Liste löscht (nach Rückfrage)
        robot.clickOn("#dataSourceList");
        robot.interact(() -> list.getSelectionModel().selectLast());
        robot.push(KeyCode.DELETE);
        assertThat(list.getItems()).hasSize(before + 1);

        // F2: ID-Feld zum Umbenennen
        robot.push(KeyCode.F2);
        assertThat(robot.lookup("#ds-id").queryAs(TextField.class).isFocused()).isTrue();
    }

    @Test
    void contextMenuOnList() {
        robot.push(KeyCode.SHORTCUT, KeyCode.DIGIT3);
        var list = robot.lookup("#dataSourceList").queryListView();
        int before = list.getItems().size();
        var menu = list.getContextMenu();
        assertThat(menu.getItems()).extracting(javafx.scene.control.MenuItem::getText)
                .contains("Neue Datenquelle", "Umbenennen", "Duplizieren", "Verbindung testen", "Löschen");
        robot.interact(() -> menu.getItems().stream().filter(i -> "menu-duplicateDataSource".equals(i.getId()))
                .findFirst().orElseThrow().fire());
        assertThat(list.getItems()).hasSize(before + 1);
    }

    @Test
    void ctrlOOpensFileOpen() {
        robot.push(KeyCode.SHORTCUT, KeyCode.O);
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(robot.lookup("#browseWorkspace").tryQuery()).isPresent();
    }
}
