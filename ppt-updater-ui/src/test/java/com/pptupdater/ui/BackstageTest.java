package com.pptupdater.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.prefs.Preferences;
import javafx.application.Application;
import javafx.scene.input.KeyCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testfx.api.FxRobot;
import org.testfx.util.WaitForAsyncUtils;

/** File view (backstage): Start, Open, About, Options. */
class BackstageTest {

    @TempDir
    Path dir;

    private final Preferences prefs = UiTestSupport.freshPreferences();
    private final FxRobot robot = new FxRobot();

    @BeforeEach
    void setUp() throws Exception {
        new AppSettings(prefs).setTheme(ThemeManager.Mode.LIGHT);
        UiTestSupport.start(prefs, DemoWorkspace.create(dir.resolve("Demo")).root());
    }

    @AfterEach
    void tearDown() throws Exception {
        UiTestSupport.stop(prefs);
    }

    private boolean open() {
        WaitForAsyncUtils.waitForFxEvents();
        return robot.lookup("#backstage").tryQuery().isPresent();
    }

    @Test
    void opensWithFileAndClosesWithEscape() throws Exception {
        robot.clickOn("#fileButton");
        assertThat(open()).isTrue();
        assertThat(robot.lookup("#recentWorkspaces").tryQuery()).isPresent();
        assertThat(robot.lookup("#createDemo").tryQuery()).isPresent();
        UiTestSupport.screenshot("backstage");
        robot.push(KeyCode.ESCAPE);
        assertThat(open()).isFalse();

        robot.clickOn("#fileButton");
        robot.clickOn("#backstageBack");
        assertThat(open()).isFalse();
    }

    @Test
    void ctrlOOpensOpenSection() {
        robot.push(KeyCode.SHORTCUT, KeyCode.O);
        assertThat(open()).isTrue();
        assertThat(robot.lookup("#browseWorkspace").tryQuery()).isPresent();
        assertThat(robot.lookup("#openRecent").tryQuery()).isPresent();
    }

    @Test
    void showsInfo() throws Exception {
        robot.clickOn("#fileButton");
        robot.clickOn("#bs-info");
        assertThat(robot.lookup("#infoFacts").tryQuery()).isPresent();
        assertThat(robot.lookup("#openLogFolder").tryQuery()).isPresent();
        // third-party licenses from the bill of materials (task thirdPartyLicenses)
        javafx.scene.control.TableView<?> licenses = robot.lookup("#thirdPartyLicenses").queryAs(
                javafx.scene.control.TableView.class);
        assertThat(licenses.getItems()).isNotEmpty().anySatisfy(item -> assertThat(item.toString())
                .contains("org.apache.poi:poi-ooxml").contains("Apache-2.0"));
        UiTestSupport.screenshot("backstage-info");
    }

    @Test
    void optionsChangeThemeAndRibbon() throws Exception {
        robot.clickOn("#fileButton");
        robot.clickOn("#bs-options");
        UiTestSupport.screenshot("backstage-options");
        robot.clickOn("#theme-dark");
        assertThat(Application.getUserAgentStylesheet()).isEqualTo(ThemeManager.userAgentStylesheet(true));
        assertThat(new AppSettings(prefs).theme()).isEqualTo(ThemeManager.Mode.DARK);
        robot.clickOn("#theme-light");
        assertThat(Application.getUserAgentStylesheet()).isEqualTo(ThemeManager.userAgentStylesheet(false));

        robot.clickOn("#optionRibbonCollapsed");
        assertThat(new AppSettings(prefs).ribbonCollapsed()).isTrue();
        robot.push(KeyCode.ESCAPE);
        assertThat(robot.lookup("#ribbonBody").query().isVisible()).isFalse();
    }
}
