package com.pptupdater.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.pptupdater.core.i18n.I18n;
import com.pptupdater.core.workspace.Workspace;
import java.nio.file.Path;
import java.util.prefs.Preferences;
import javafx.scene.control.Labeled;
import javafx.scene.control.MenuButton;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testfx.api.FxRobot;
import org.testfx.util.WaitForAsyncUtils;

/** Sprache ohne Neustart umschalten: Statusleiste, Optionen und Startbildschirm. */
class LanguageSwitchTest {

    @TempDir
    Path dir;

    private final Preferences prefs = UiTestSupport.freshPreferences();
    private final FxRobot robot = new FxRobot();
    private final TestDialogs dialogs = new TestDialogs();

    private Workspace startDemo() throws Exception {
        Workspace workspace = DemoWorkspace.create(dir.resolve("Demo"));
        UiTestSupport.start(prefs, workspace.root(), path -> { }, dialogs, name -> null);
        return workspace;
    }

    @AfterEach
    void tearDown() throws Exception {
        UiTestSupport.stop(prefs);
        I18n.force(I18n.Language.GERMAN);
    }

    private void chooseInStatusBar(I18n.Language language) {
        MenuButton button = robot.lookup("#languageButton").queryAs(MenuButton.class);
        robot.interact(() -> button.getItems().stream()
                .filter(i -> i.getId().equals("languageMenu-" + language.name().toLowerCase(java.util.Locale.ROOT)))
                .findFirst().orElseThrow().fire());
        WaitForAsyncUtils.waitForFxEvents();
    }

    private String text(String query) {
        return robot.lookup(query).queryAs(Labeled.class).getText();
    }

    @Test
    void statusBarSwitchesImmediatelyAndKeepsPage() throws Exception {
        startDemo();
        robot.clickOn("#nav-datasources");
        assertThat(text("#languageButton")).isEqualTo("DE");

        chooseInStatusBar(I18n.Language.ENGLISH);
        assertThat(I18n.english()).isTrue();
        assertThat(new AppSettings(prefs).language()).isEqualTo(I18n.Language.ENGLISH);
        assertThat(text("#languageButton")).isEqualTo("EN");
        assertThat(text("#nav-datasources")).isEqualTo("Data Sources");
        assertThat(robot.lookup("#nav-datasources").queryAs(ToggleButton.class).isSelected()).isTrue();
        assertThat(robot.lookup("#dataSourceList").tryQuery()).isPresent();
        assertThat(UiTestSupport.toasts(robot)).contains("Language: English");
        UiTestSupport.screenshot("language-statusbar");

        chooseInStatusBar(I18n.Language.GERMAN);
        assertThat(I18n.english()).isFalse();
        assertThat(text("#nav-datasources")).isEqualTo("Datenquellen");
    }

    @Test
    void cancelKeepsLanguageAndUnsavedChanges() throws Exception {
        startDemo();
        robot.clickOn("#nav-datasources");
        TextField description = robot.lookup("#ds-description").queryAs(TextField.class);
        robot.interact(() -> description.setText("geändert"));
        dialogs.saveAnswer = Dialogs.SaveChoice.CANCEL;

        chooseInStatusBar(I18n.Language.ENGLISH);
        assertThat(dialogs.questions).singleElement().asString()
                .startsWith("Möchten Sie die Änderungen im Arbeitsverzeichnis „Demo“ speichern?");
        assertThat(I18n.english()).isFalse();
        assertThat(new AppSettings(prefs).language()).isNotEqualTo(I18n.Language.ENGLISH);
        assertThat(robot.lookup("#ds-description").queryAs(TextField.class).getText()).isEqualTo("geändert");
        MenuButton button = robot.lookup("#languageButton").queryAs(MenuButton.class);
        assertThat(button.getItems().stream().filter(i -> ((RadioMenuItem) i).isSelected()).map(i -> i.getId()))
                .containsExactly("languageMenu-system");
    }

    @Test
    void optionsSwitchAndStayOpen() throws Exception {
        startDemo();
        robot.clickOn("#fileButton");
        robot.clickOn("#bs-options");
        robot.clickOn("#language-english");
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(I18n.english()).isTrue();
        assertThat(robot.lookup("#backstage").tryQuery()).isPresent();
        assertThat(robot.lookup("#bs-options").queryAs(ToggleButton.class).isSelected()).isTrue();
        assertThat(text("#bs-options")).isEqualTo("Options");
    }

    @Test
    void welcomeScreenSwitches() throws Exception {
        UiTestSupport.start(prefs, null, path -> { }, dialogs, name -> null);
        robot.clickOn("#welcome-lang-en");
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(I18n.english()).isTrue();
        assertThat(text("#bs-options")).isEqualTo("Options");
        assertThat(robot.lookup("#welcome-lang-en").query().getStyleClass()).contains("selected");
        UiTestSupport.screenshot("language-welcome");

        robot.clickOn("#welcome-lang-de");
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(text("#bs-options")).isEqualTo("Optionen");
    }
}
