package com.pptupdater.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.pptupdater.core.config.ParameterType;
import com.pptupdater.core.config.PresentationConfig;
import com.pptupdater.core.workspace.Workspace;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Map;
import java.util.prefs.Preferences;
import javafx.scene.control.DatePicker;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextField;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testfx.api.FxRobot;
import org.testfx.util.WaitForAsyncUtils;

/** Vorschlagswerte der Laufparameter: im Laufformular und im Parameter-Editor. */
class ParameterDefaultsTest {

    @TempDir
    Path dir;

    private final Preferences prefs = UiTestSupport.freshPreferences();
    private final FxRobot robot = new FxRobot();

    @AfterEach
    void tearDown() throws Exception {
        UiTestSupport.stop(prefs);
    }

    private Workspace workspace(Map<String, String> defaults) throws Exception {
        Workspace ws = DemoWorkspace.create(dir.resolve("Demo"));
        PresentationConfig c = ws.loadPresentation("monatsreport-fonds").config();
        ws.savePresentation("monatsreport-fonds", new PresentationConfig(c.name(), c.template(), c.output(),
                c.parameters(), c.bindings(), c.series(), c.locale(), c.checks(), c.append(), c.properties(),
                c.markFinal(), c.protection(), c.colors(), defaults));
        return ws;
    }

    @Test
    void runFormUsesDefaults() throws Exception {
        Workspace ws = workspace(Map.of("stichtag", "monatsende(-2)", "fundId", "F001"));
        UiTestSupport.start(prefs, ws.root(), p -> { });

        assertThat(robot.lookup("#param-fundId").queryAs(TextField.class).getText()).isEqualTo("F001");
        assertThat(robot.lookup("#param-stichtag").queryAs(DatePicker.class).getValue())
                .isEqualTo(ParameterType.DATE.parse("monatsende(-2)", LocalDate.now()));
    }

    @Test
    void lastValueWinsOverFixedDefaultButNotOverRelativeDate() {
        assertThat(RunView.suggestion(ParameterType.STRING, "F002", "F001")).isEqualTo("F002");
        assertThat(RunView.suggestion(ParameterType.STRING, null, "F001")).isEqualTo("F001");
        assertThat(RunView.suggestion(ParameterType.DATE, "30.09.2026", "monatsende(-1)")).isEqualTo("monatsende(-1)");
        assertThat(RunView.suggestion(ParameterType.DATE, "30.09.2026", "31.12.2025")).isEqualTo("30.09.2026");
        assertThat(RunView.suggestion(ParameterType.DATE, null, null)).isNull();
    }

    @Test
    void editorSavesDefaults() throws Exception {
        Workspace ws = workspace(Map.of());
        UiTestSupport.start(prefs, ws.root(), p -> { });
        robot.clickOn("#nav-presentations");
        WaitForAsyncUtils.waitForFxEvents();
        robot.interact(() -> robot.lookup(".tab-pane").queryAs(TabPane.class).getSelectionModel().select(0));
        robot.interact(() -> robot.lookup("#param-default-0").queryAs(TextField.class).setText("monatsende(-1)"));
        robot.interact(() -> robot.lookup("#param-default-1").queryAs(TextField.class).setText("F001"));
        UiTestSupport.screenshot("presentations-parameter-defaults");
        robot.interact(() -> robot.lookup("#savePresentation").queryButton().fire());

        assertThat(ws.loadPresentation("monatsreport-fonds").config().defaults())
                .containsExactly(Map.entry("stichtag", "monatsende(-1)"), Map.entry("fundId", "F001"));
    }

    @Test
    void showsProblemsForMissingParameterWithoutDefault() throws Exception {
        Workspace ws = workspace(Map.of());
        UiTestSupport.start(prefs, ws.root(), p -> { });
        robot.interact(() -> robot.lookup("#param-fundId").queryAs(TextField.class).setText(""));
        robot.clickOn("#runButton");
        WaitForAsyncUtils.waitFor(60, java.util.concurrent.TimeUnit.SECONDS,
                () -> robot.lookup("#problems").tryQuery().isPresent());
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(robot.from(robot.lookup("#problems").queryParent()).lookup(".label")
                .queryAllAs(javafx.scene.control.Label.class))
                .extracting(javafx.scene.control.Label::getText).anyMatch(t -> t.contains("Parameter 'fundId' fehlt"));
        assertThat(robot.lookup("#runButton").queryButton().isDisabled()).isFalse();
    }
}
