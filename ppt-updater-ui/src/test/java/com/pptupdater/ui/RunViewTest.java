package com.pptupdater.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.pptupdater.core.run.BindingResult;
import com.pptupdater.core.run.BindingStatus;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.prefs.Preferences;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.Region;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testfx.api.FxRobot;
import org.testfx.util.WaitForAsyncUtils;

/** "Run" workflow like a user, against the demo workspace. */
class RunViewTest {

    @TempDir
    Path dir;

    private final Preferences prefs = UiTestSupport.freshPreferences();
    private final FxRobot robot = new FxRobot();
    private final List<Path> opened = new ArrayList<>();
    private Path workspace;

    @BeforeEach
    void setUp() throws Exception {
        workspace = DemoWorkspace.create(dir.resolve("Demo")).root();
        UiTestSupport.start(prefs, workspace, opened::add);
    }

    @AfterEach
    void tearDown() throws Exception {
        UiTestSupport.stop(prefs);
    }

    private void waitFor(String selector) throws Exception {
        WaitForAsyncUtils.waitFor(60, TimeUnit.SECONDS, () -> robot.lookup(selector).tryQuery().isPresent());
        WaitForAsyncUtils.waitForFxEvents();
    }

    private void setFund(String value) {
        TextField fund = robot.lookup("#param-fundId").queryAs(TextField.class);
        robot.interact(() -> fund.setText(value));
    }

    @Test
    void runsDemoPresentationAndShowsProtocol() throws Exception {
        ListView<?> list = robot.lookup("#presentationList").queryAs(ListView.class);
        assertThat(list.getItems()).hasSize(3);
        assertThat(robot.lookup("#presentationTitle").queryAs(Label.class).getText()).isEqualTo("Fund Monthly Report");
        DatePicker date = robot.lookup("#param-asOfDate").queryAs(DatePicker.class);
        assertThat(date.getValue()).as("Vorschlagswert der Demo: Stichtag der Beispieldaten")
                .isEqualTo(LocalDate.of(2026, 10, 31));
        assertThat(robot.lookup("#param-fundId").queryAs(TextField.class).getText()).isEqualTo("F001");

        robot.interact(() -> date.getEditor().setText("31.10.2026"));
        setFund("F001");
        UiTestSupport.screenshot("run-form");
        robot.clickOn("#runButton");
        waitFor("#resultStatus");

        assertThat(robot.lookup("#resultStatus").queryAs(Label.class).getText())
                .isEqualTo("Präsentation erzeugt – bitte Warnungen prüfen");
        Label messages = robot.lookup("#resultMessages").queryAs(Label.class);
        assertThat(messages.isVisible()).isTrue();
        assertThat(messages.getText()).startsWith("Meldungen:\n• tbl_key_figures: Vorlage hat 2 Datenzeile(n), Abfrage lieferte 4");
        assertThat(messages.getMinHeight()).as("Meldung wird nicht abgeschnitten").isEqualTo(Region.USE_PREF_SIZE);
        assertThat(robot.lookup("#resultFile").queryAs(Label.class).getText())
                .isEqualTo("MonthlyReport_F001_2026-10-31.pptx");
        assertThat(workspace.resolve("output/MonthlyReport_F001_2026-10-31.pptx")).exists();

        @SuppressWarnings("unchecked")
        TableView<BindingResult> table = robot.lookup("#protocolTable").queryAs(TableView.class);
        // one entry per binding and slide copy; warnings only for the tables with more rows than the template
        assertThat(table.getItems()).filteredOn(b -> b.status() != BindingStatus.OK)
                .extracting(BindingResult::shape, BindingResult::status).containsExactly(
                        org.assertj.core.groups.Tuple.tuple("tbl_key_figures", BindingStatus.WARNING),
                        org.assertj.core.groups.Tuple.tuple("txt_comment", BindingStatus.SKIPPED),
                        org.assertj.core.groups.Tuple.tuple("tbl_annual_returns", BindingStatus.WARNING),
                        org.assertj.core.groups.Tuple.tuple("tbl_performance", BindingStatus.WARNING));

        int kpi = table.getItems().indexOf(table.getItems().stream()
                .filter(b -> b.shape().equals("tbl_key_figures")).findFirst().orElseThrow());
        robot.interact(() -> table.getSelectionModel().select(kpi));
        assertThat(robot.lookup("#bindingDetail").queryAs(TextArea.class).getText())
                .startsWith("tbl_key_figures (Tabelle) – Warnung\n• Vorlage hat 2 Datenzeile(n), Abfrage lieferte 4")
                .contains("Datenquelle: funddata · Prüfsumme der Daten: ").contains("…\nSELECT label, value_month");
        UiTestSupport.screenshot("run-result");

        // with a long report the button is below the visible area: fire it directly
        robot.interact(() -> robot.lookup("#openResult").queryButton().fire());
        assertThat(opened).containsExactly(workspace.resolve("output/MonthlyReport_F001_2026-10-31.pptx"));

        // export the report as Excel (F18): suggested next to the JSON report
        robot.interact(() -> robot.lookup("#exportProtocol").queryButton().fire());
        Path xlsx = workspace.resolve("output/MonthlyReport_F001_2026-10-31.report.xlsx");
        assertThat(xlsx).isNotEmptyFile();
        assertThat(opened).last().isEqualTo(xlsx);
        assertThat(UiTestSupport.toasts(robot))
                .contains("Excel-Protokoll gespeichert: MonthlyReport_F001_2026-10-31.report.xlsx");

        // PDF via LibreOffice, if installed
        if (com.pptupdater.core.pdf.PdfConverter.find(System::getenv).isPresent()) {
            robot.interact(() -> robot.lookup("#exportPdf").queryButton().fire());
            Path pdf = workspace.resolve("output/MonthlyReport_F001_2026-10-31.pdf");
            WaitForAsyncUtils.waitFor(120, TimeUnit.SECONDS, () -> opened.contains(pdf));
            assertThat(pdf).isNotEmptyFile();
        }

        // history: second run with another fund, then show the first one again
        ListView<?> history = robot.lookup("#runHistory").queryAs(ListView.class);
        assertThat(history.getItems()).hasSize(1);
        setFund("F002");
        robot.interact(() -> robot.lookup("#runButton").queryButton().fire());
        WaitForAsyncUtils.waitFor(60, TimeUnit.SECONDS, () -> history.getItems().size() == 2);
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(robot.lookup("#resultFile").queryAs(Label.class).getText())
                .isEqualTo("MonthlyReport_F002_2026-10-31.pptx");
        robot.interact(() -> history.getSelectionModel().select(1));
        assertThat(robot.lookup("#resultFile").queryAs(Label.class).getText())
                .isEqualTo("MonthlyReport_F001_2026-10-31.pptx");
        var scroll = robot.lookup("#runScroll").queryAs(javafx.scene.control.ScrollPane.class);
        robot.interact(() -> scroll.setVvalue(1));
        UiTestSupport.screenshot("run-history");

        assertThat(new AppSettings(prefs).lastParameter("monthly-report", "fundId")).as("zuletzt verwendet")
                .contains("F002");
        assertThat(new AppSettings(prefs).lastParameter("monthly-report", "asOfDate")).contains("31.10.2026");
    }

    @Test
    void runsSeriesForAllFunds() throws Exception {
        var toggle = robot.lookup("#seriesToggle").queryAs(javafx.scene.control.CheckBox.class);
        assertThat(toggle.isVisible()).isTrue();
        assertThat(toggle.getText()).isEqualTo("Serienlauf: eine Präsentation je Fund ID (Werte aus Abfrage)");
        DatePicker date = robot.lookup("#param-asOfDate").queryAs(DatePicker.class);
        robot.interact(() -> date.getEditor().setText("31.10.2026"));
        robot.interact(() -> toggle.setSelected(true));
        assertThat(robot.lookup("#param-fundId").query().isDisabled()).isTrue();
        assertThat(robot.lookup("#runButton").queryButton().getText()).isEqualTo("Serie erzeugen");

        robot.interact(() -> robot.lookup("#runButton").queryButton().fire());
        waitFor("#seriesStatus");

        assertThat(robot.lookup("#seriesStatus").queryAs(Label.class).getText())
                .isEqualTo("Serie erzeugt: 2 Präsentation(en) je Fund ID");
        @SuppressWarnings("unchecked")
        TableView<com.pptupdater.core.run.SeriesRunner.Item> items =
                robot.lookup("#seriesTable").queryAs(TableView.class);
        assertThat(items.getItems()).extracting(i -> i.value() + " " + i.status())
                .containsExactly("F001 WARNING", "F002 OK");
        robot.interact(() -> items.getSelectionModel().select(1));
        assertThat(robot.lookup("#resultFile").queryAs(Label.class).getText())
                .isEqualTo("MonthlyReport_F002_2026-10-31.pptx");
        assertThat(workspace.resolve("output/MonthlyReport_F001_2026-10-31.pptx")).exists();
        var scroll = robot.lookup("#runScroll").queryAs(javafx.scene.control.ScrollPane.class);
        robot.interact(() -> scroll.setVvalue(0.25));
        UiTestSupport.screenshot("run-series");
        assertThat(robot.lookup("#runHistory").queryAs(ListView.class).getItems()).hasSize(2);
    }

    @Test
    void blockingCheckShowsCopyableErrorText() throws Exception {
        DatePicker date = robot.lookup("#param-asOfDate").queryAs(DatePicker.class);
        robot.interact(() -> date.getEditor().setText("31.10.2026"));
        setFund("1");
        robot.clickOn("#runButton");
        waitFor("#problems");

        robot.clickOn("#copyProblems");
        WaitForAsyncUtils.waitForFxEvents();
        String copied = WaitForAsyncUtils.asyncFx(() -> javafx.scene.input.Clipboard.getSystemClipboard().getString())
                .get(10, TimeUnit.SECONDS);
        assertThat(copied).startsWith("Lauf nicht möglich\n• ")
                .contains("Prüfung 'Key figures available for the reporting date' verhindert den Lauf");
    }

    @Test
    void helpers() {
        assertThat(RunView.label("fundId")).isEqualTo("Fund ID");
        assertThat(RunView.label("asOfDate")).isEqualTo("As of date");
        assertThat(RunView.label("fund_name")).isEqualTo("Fund name");
        assertThat(RunView.label("ISIN")).isEqualTo("ISIN");
        assertThat(RunView.label("stichtag")).isEqualTo("Stichtag");
        assertThat(RunView.defaultReportingDate(LocalDate.of(2026, 11, 18))).isEqualTo(LocalDate.of(2026, 10, 31));
        assertThat(RunView.defaultReportingDate(LocalDate.of(2026, 3, 1))).isEqualTo(LocalDate.of(2026, 2, 28));
        var converter = new RunView.GermanDateConverter();
        assertThat(converter.fromString("31.10.2026")).isEqualTo(LocalDate.of(2026, 10, 31));
        assertThat(converter.fromString("2026-10-31")).isEqualTo(LocalDate.of(2026, 10, 31));
        assertThat(converter.fromString("morgen")).isNull();
        assertThat(converter.toString(LocalDate.of(2026, 1, 5))).isEqualTo("05.01.2026");
    }
}
