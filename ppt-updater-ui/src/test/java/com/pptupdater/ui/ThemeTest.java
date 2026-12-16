package com.pptupdater.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.prefs.Preferences;
import javafx.application.Application;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testfx.api.FxRobot;

class ThemeTest {

    @TempDir
    Path dir;

    private final Preferences prefs = UiTestSupport.freshPreferences();
    private final FxRobot robot = new FxRobot();

    @AfterEach
    void tearDown() throws Exception {
        UiTestSupport.stop(prefs);
    }

    @Test
    void switchesAndRemembersTheme() throws Exception {
        new AppSettings(prefs).setTheme(ThemeManager.Mode.LIGHT);
        UiTestSupport.start(prefs, DemoWorkspace.create(dir.resolve("Demo")).root());
        assertThat(Application.getUserAgentStylesheet()).isEqualTo(ThemeManager.userAgentStylesheet(false));

        robot.clickOn("#ribbon-view");
        robot.clickOn("#view-theme-dark");

        assertThat(Application.getUserAgentStylesheet()).isEqualTo(ThemeManager.userAgentStylesheet(true));
        assertThat(new AppSettings(prefs).theme()).isEqualTo(ThemeManager.Mode.DARK);
        UiTestSupport.screenshot("dark-run");
        robot.clickOn("#nav-presentations");
        UiTestSupport.screenshot("dark-presentations");
        robot.clickOn("#nav-datasources");
        UiTestSupport.screenshot("dark-datasources");

        // zurück auf hell, damit andere Tests nicht dunkel starten
        robot.clickOn("#ribbon-view");
        robot.clickOn("#view-theme-light");
        assertThat(Application.getUserAgentStylesheet()).isEqualTo(ThemeManager.userAgentStylesheet(false));
    }
}
