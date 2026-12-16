package com.pptupdater.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.Set;
import java.util.prefs.Preferences;
import javafx.scene.control.ToggleButton;
import javafx.scene.input.KeyCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testfx.api.FxRobot;
import org.testfx.util.WaitForAsyncUtils;

/** KeyTips: Alt blendet Buchstaben ein, Buchstaben wählen Registerkarte und Befehl. */
class KeyTipsTest {

    @TempDir
    Path dir;

    private final Preferences prefs = UiTestSupport.freshPreferences();
    private final FxRobot robot = new FxRobot();

    @BeforeEach
    void setUp() throws Exception {
        UiTestSupport.start(prefs, DemoWorkspace.create(dir.resolve("Demo")).root());
    }

    @AfterEach
    void tearDown() throws Exception {
        UiTestSupport.stop(prefs);
    }

    private KeyTips keyTips() {
        WaitForAsyncUtils.waitForFxEvents();
        return robot.lookup(".main-view").queryAs(MainView.class).keyTips();
    }

    private boolean selected(String id) {
        return robot.lookup("#" + id).queryAs(ToggleButton.class).isSelected();
    }

    @Test
    void altShowsTabsThenCommands() throws Exception {
        robot.push(KeyCode.ALT);
        assertThat(keyTips().level()).isEqualTo(KeyTips.Level.TABS);
        assertThat(keyTips().targets()).containsKeys("D", "S", "P", "Q", "A", "H", "1", "2", "3");
        assertThat(robot.lookup("#keytip-P").tryQuery()).isPresent();
        UiTestSupport.screenshot("keytips");

        robot.push(KeyCode.P);
        assertThat(selected("nav-presentations")).isTrue();
        assertThat(keyTips().level()).isEqualTo(KeyTips.Level.COMMANDS);
        assertThat(keyTips().targets().get("N").getId()).isEqualTo("addPresentation");
        assertThat(keyTips().targets().get("S").getId()).isEqualTo("savePresentation");
        UiTestSupport.screenshot("keytips-commands");

        robot.push(KeyCode.ESCAPE);
        assertThat(keyTips().level()).isEqualTo(KeyTips.Level.TABS);
        robot.push(KeyCode.ESCAPE);
        assertThat(keyTips().level()).isEqualTo(KeyTips.Level.OFF);
        assertThat(robot.lookup(".keytip").tryQuery()).isEmpty();
    }

    @Test
    void altLetterJumpsToTabAndRunsCommand() {
        robot.push(KeyCode.ALT, KeyCode.Q);
        assertThat(selected("nav-datasources")).isTrue();
        assertThat(keyTips().level()).isEqualTo(KeyTips.Level.COMMANDS);

        // „Neue Datenquelle“ hat N
        int before = robot.lookup("#dataSourceList").queryListView().getItems().size();
        robot.push(KeyCode.N);
        assertThat(robot.lookup("#dataSourceList").queryListView().getItems()).hasSize(before + 1);
        assertThat(keyTips().level()).isEqualTo(KeyTips.Level.OFF);
    }

    @Test
    void altDOpensFile() {
        robot.push(KeyCode.ALT, KeyCode.D);
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(robot.lookup("#backstage").tryQuery()).isPresent();
        // in der Datei-Ansicht keine KeyTips
        robot.push(KeyCode.ALT);
        assertThat(keyTips().level()).isEqualTo(KeyTips.Level.OFF);
    }

    @Test
    void mouseClickHides() {
        robot.push(KeyCode.F10);
        assertThat(keyTips().level()).isEqualTo(KeyTips.Level.TABS);
        robot.clickOn("#presentationTitle");
        assertThat(keyTips().level()).isEqualTo(KeyTips.Level.OFF);
    }

    @Test
    void assignsFirstFreeLetter() {
        assertThat(KeyTips.assign("Präsentation erzeugen", Set.of())).isEqualTo("P");
        assertThat(KeyTips.assign("Präsentation erzeugen", Set.of("P"))).isEqualTo("R");
        assertThat(KeyTips.assign("Öffnen", Set.of("F", "N", "E"))).isEqualTo("1");
    }
}
