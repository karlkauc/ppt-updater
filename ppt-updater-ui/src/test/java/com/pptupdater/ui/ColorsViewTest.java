package com.pptupdater.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.pptupdater.core.config.ColorConfig;
import com.pptupdater.core.config.ConfigLoader;
import com.pptupdater.core.workspace.Workspace;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.prefs.Preferences;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testfx.api.FxRobot;
import org.testfx.util.WaitForAsyncUtils;

/** Seite „Farben“ (colors.json) gegen das Demo-Arbeitsverzeichnis. */
class ColorsViewTest {

    @TempDir
    Path dir;

    private final Preferences prefs = UiTestSupport.freshPreferences();
    private final FxRobot robot = new FxRobot();
    private Workspace workspace;

    @BeforeEach
    void setUp() throws Exception {
        workspace = DemoWorkspace.create(dir.resolve("Demo"));
        UiTestSupport.start(prefs, workspace.root());
        robot.press(KeyCode.SHORTCUT, KeyCode.DIGIT4).release(KeyCode.DIGIT4, KeyCode.SHORTCUT);
        WaitForAsyncUtils.waitForFxEvents();
    }

    @AfterEach
    void tearDown() throws Exception {
        UiTestSupport.stop(prefs);
    }

    private TextField field(String id) {
        return robot.lookup("#" + id).queryAs(TextField.class);
    }

    private void set(String id, String text) {
        var node = robot.lookup("#" + id).query();
        robot.interact(() -> {
            if (node instanceof ComboBox<?> c) {
                c.getEditor().setText(text);
            } else {
                ((TextField) node).setText(text);
            }
        });
    }

    private void click(String id) {
        robot.interact(() -> robot.lookup("#" + id).queryButton().fire());
    }

    private ColorConfig saved() throws Exception {
        return new ConfigLoader().loadColors(workspace.colorsFile());
    }

    @Test
    void showsDemoColorsAndSavesChanges() throws Exception {
        assertThat(robot.lookup("#nav-colors").queryAs(javafx.scene.control.ToggleButton.class).isSelected()).isTrue();
        assertThat(field("color-name-0").getText()).isEqualTo("ci-blue");
        assertThat(field("color-hex-0").getText()).isEqualTo("2E86AB");
        assertThat(robot.lookup("#paletteStrip").queryAs(javafx.scene.layout.HBox.class).getChildren()).hasSize(5);
        UiTestSupport.screenshot("colors");

        // Umbenennen zieht Palette und Zuordnungen mit
        set("color-name-2", "ci-silber");
        assertThat(robot.lookup("#palette-color-1").queryAs(ComboBox.class).getEditor().getText())
                .isEqualTo("ci-silber");
        click("addColor");
        set("color-name-6", "ci-purple");
        set("color-hex-6", "#7030a0");
        click("addSeriesColor");
        set("series-key-1", "F002");
        set("series-color-1", "ci-purple");
        click("saveColors");

        ColorConfig colors = saved();
        assertThat(colors.colors()).containsEntry("ci-purple", "7030A0").containsKey("ci-silber")
                .doesNotContainKey("ci-gray");
        assertThat(colors.series()).containsEntry("Benchmark", "ci-silber").containsEntry("F002", "ci-purple");
        assertThat(colors.palette()).contains("ci-silber");
        assertThat(UiTestSupport.toasts(robot)).contains("Gespeichert.");
    }

    @Test
    void unknownColorIsNotSaved() throws Exception {
        String before = Files.readString(workspace.colorsFile());
        click("addCategoryColor");
        set("category-key-9", "Commodities");
        set("category-color-9", "ci-unbekannt");
        click("saveColors");

        Label banner = robot.lookup("#colorsBanner").queryAs(Label.class);
        assertThat(banner.isVisible()).isTrue();
        assertThat(banner.getText()).contains("ci-unbekannt");
        assertThat(Files.readString(workspace.colorsFile())).isEqualTo(before);

        click("discardColors");
        assertThat(banner.isVisible()).isFalse();
        assertThat(robot.lookup("#category-key-9").tryQuery()).isEmpty();
    }

    @Test
    void createsFileWhenMissing() throws Exception {
        Files.delete(workspace.colorsFile());
        robot.interact(() -> robot.lookup("#nav-run").queryAs(javafx.scene.control.ToggleButton.class).fire());
        robot.interact(() -> robot.lookup("#nav-colors").queryAs(javafx.scene.control.ToggleButton.class).fire());
        assertThat(robot.lookup("#color-name-0").tryQuery()).isEmpty();

        click("addColor");
        set("color-hex-0", "003366");
        click("saveColors");
        assertThat(saved().colors()).containsEntry("farbe-1", "003366");
    }
}
