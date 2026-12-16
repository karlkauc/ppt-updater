package com.pptupdater.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.prefs.Preferences;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.BorderPane;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testfx.api.FxRobot;
import org.testfx.util.WaitForAsyncUtils;

class MainViewTest {

    @TempDir
    Path dir;

    private final Preferences prefs = UiTestSupport.freshPreferences();
    private final FxRobot robot = new FxRobot();

    @AfterEach
    void tearDown() throws Exception {
        UiTestSupport.stop(prefs);
    }

    @Test
    void showsWelcomeWithoutWorkspace() throws Exception {
        UiTestSupport.start(prefs, null);
        UiTestSupport.screenshot("welcome");
        assertThat(robot.lookup("#openWorkspace").tryQuery()).isPresent();
        assertThat(robot.lookup("#createDemo").tryQuery()).isPresent();
    }

    @Test
    void emptyWorkspaceShowsHelpfulEmptyStates() throws Exception {
        Path ws = com.pptupdater.core.workspace.Workspace.open(dir.resolve("Leer")).root();
        UiTestSupport.start(prefs, ws);

        assertThat(robot.lookup("Noch keine Präsentation").tryQuery()).isPresent();
        UiTestSupport.screenshot("empty-run");
        robot.clickOn("#goToPresentations");
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(robot.lookup("#nav-presentations").queryAs(ToggleButton.class).isSelected()).isTrue();
        assertThat(robot.lookup("#emptyCreatePresentation").tryQuery()).isPresent();

        robot.clickOn("#nav-datasources");
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(robot.lookup("Noch keine Datenquelle").tryQuery()).isPresent();
        robot.clickOn("#emptyAddDataSource");
        assertThat(robot.lookup("#ds-id").queryAs(javafx.scene.control.TextField.class).getText())
                .isEqualTo("datenquelle");
    }

    @Test
    void welcomeListsRecentWorkspaces() throws Exception {
        Path a = java.nio.file.Files.createDirectories(dir.resolve("Berichte A"));
        Path b = java.nio.file.Files.createDirectories(dir.resolve("Berichte B"));
        AppSettings settings = new AppSettings(prefs);
        settings.setWorkspace(a);
        settings.setWorkspace(b);
        settings.setWorkspace(a);
        assertThat(settings.recentWorkspaces()).containsExactly(a.toAbsolutePath(), b.toAbsolutePath());
        settings.clearWorkspace();

        UiTestSupport.start(prefs, null);
        var recent = robot.lookup("#recentWorkspaces").queryAs(javafx.scene.layout.VBox.class);
        assertThat(robot.from(recent).lookup(".hyperlink").queryAll()).hasSize(2);
        UiTestSupport.screenshot("welcome-recent");
        robot.interact(() -> robot.from(recent).lookup(".hyperlink")
                .queryAs(javafx.scene.control.Hyperlink.class).fire());
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(robot.lookup("#workspaceLabel").queryAs(javafx.scene.control.Labeled.class).getText()).isEqualTo("Berichte A");
    }

    @Test
    void opensLastWorkspaceAndNavigates() throws Exception {
        Path ws = DemoWorkspace.create(dir.resolve("Demo")).root();
        UiTestSupport.start(prefs, ws);

        javafx.scene.control.Labeled label = robot.lookup("#workspaceLabel").queryAs(javafx.scene.control.Labeled.class);
        assertThat(label.getText()).isEqualTo("Demo");
        assertThat(robot.lookup("#nav-run").queryAs(ToggleButton.class).isSelected()).isTrue();
        UiTestSupport.screenshot("main");

        robot.clickOn("#nav-datasources");
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(robot.lookup("#nav-datasources").queryAs(ToggleButton.class).isSelected()).isTrue();
        assertThat(robot.lookup("#nav-run").queryAs(ToggleButton.class).isSelected()).isFalse();
        BorderPane main = robot.lookup(".main-view").queryAs(BorderPane.class);
        assertThat(robot.from(main.getCenter()).lookup("Datenquellen").tryQuery()).isPresent();

        robot.clickOn("#fileButton");
        robot.clickOn("#changeWorkspace");
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(robot.lookup("#openWorkspace").tryQuery()).isPresent();
    }
}
