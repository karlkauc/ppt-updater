package com.pptupdater.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.pptupdater.core.secret.InMemorySecretStore;
import com.pptupdater.core.workspace.Workspace;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.prefs.Preferences;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testfx.api.FxRobot;
import org.testfx.util.WaitForAsyncUtils;

/** Seite „Datenquellen“ gegen das Demo-Arbeitsverzeichnis. */
class DataSourcesViewTest {

    @TempDir
    Path dir;

    private final Preferences prefs = UiTestSupport.freshPreferences();
    private final FxRobot robot = new FxRobot();
    private final TestDialogs dialogs = new TestDialogs();
    private final List<String> questions = dialogs.questions;
    private Workspace workspace;
    private final InMemorySecretStore store = UiTestSupport.windowsLikeStore();

    @BeforeEach
    void setUp() throws Exception {
        workspace = DemoWorkspace.create(dir.resolve("Demo"));
        UiTestSupport.start(prefs, workspace.root(), path -> { }, dialogs, Map.of("CRM_PASSWORD", "geheim")::get,
                store);
        robot.clickOn("#nav-datasources");
        WaitForAsyncUtils.waitForFxEvents();
    }

    @AfterEach
    void tearDown() throws Exception {
        UiTestSupport.stop(prefs);
    }

    private ListView<?> list() {
        return robot.lookup("#dataSourceList").queryAs(ListView.class);
    }

    private TextField field(String id) {
        return robot.lookup("#ds-" + id).queryAs(TextField.class);
    }

    private void type(String id, String text) {
        TextField f = field(id);
        robot.interact(() -> f.setText(text));
    }

    private String label(String id) {
        return robot.lookup("#" + id).queryAs(Label.class).getText();
    }

    private void select(int index) {
        robot.interact(() -> list().getSelectionModel().select(index));
    }

    @Test
    void showsDemoSourcesAndTestsConnection() throws Exception {
        // Demo: Datenbank, Excel-Mappe, CSV-Datei und feste Werte
        assertThat(list().getItems()).hasSize(4);
        assertThat(field("id").getText()).isEqualTo("fondsdaten");
        assertThat(field("url").getText()).startsWith("jdbc:h2:mem:demo_fondsdaten");
        assertThat(label("passwordStatus")).startsWith("Kein Passwort gespeichert");

        robot.interact(() -> robot.lookup("#testConnection").queryButton().fire());
        WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS, () -> label("testResult").startsWith("Verbunden"));
        assertThat(label("testResult")).startsWith("Verbunden: H2 ");
        UiTestSupport.screenshot("datasources");
    }

    @Test
    @SuppressWarnings("unchecked")
    void presentationsTestQueriesAgainstUnsavedSources() throws Exception {
        robot.clickOn("#addDataSource");
        type("id", "neu");
        type("url", "jdbc:h2:mem:ungespeichert");
        assertThat(workspace.loadDataSources().find("neu")).isEmpty();

        robot.clickOn("#nav-presentations");
        WaitForAsyncUtils.waitForFxEvents();
        javafx.scene.control.TabPane tabs = robot.lookup(".tab-pane").queryAs(javafx.scene.control.TabPane.class);
        robot.interact(() -> tabs.getSelectionModel().select(1));
        javafx.scene.control.TableView<PresentationModel.Binding> table =
                robot.lookup("#bindingTable").queryAs(javafx.scene.control.TableView.class);
        robot.interact(() -> table.getSelectionModel().select(table.getItems().stream()
                .filter(b -> b.shape.equals("tbl_kennzahlen")).findFirst().orElseThrow()));
        javafx.scene.control.ComboBox<String> source =
                robot.lookup("#binding-source").queryAs(javafx.scene.control.ComboBox.class);
        assertThat(source.getItems()).contains("neu");
        robot.interact(() -> {
            source.setValue("neu");
            robot.lookup("#binding-query").queryAs(SqlEditor.class).setText("SELECT 42 AS antwort");
            robot.lookup("#testQuery").queryButton().fire();
        });
        WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS,
                () -> label("previewInfo").contains("ungespeicherte Datenquellen"));
        assertThat(label("previewInfo")).startsWith("1 Zeile");
        // gespeichert ist weiterhin nichts
        assertThat(workspace.loadDataSources().find("neu")).isEmpty();
    }

    @Test
    void addsNewSourceAndSaves() throws Exception {
        robot.clickOn("#addDataSource");
        assertThat(list().getItems()).hasSize(5);
        type("id", "crm");
        type("description", "CRM-System");
        type("url", "jdbc:postgresql://crm-db:5432/crm");
        type("user", "report");
        type("passwordEnv", "CRM_PASSWORD");
        type("timeout", "120");
        type("maxRows", "5000");
        type("maxConnections", "8");
        assertThat(label("passwordStatus")).isEqualTo("Umgebungsvariable ist gesetzt.");
        type("passwordEnv", "FEHLT");
        assertThat(label("passwordStatus")).contains("setx FEHLT");
        type("passwordEnv", "CRM_PASSWORD");

        robot.clickOn("#saveDataSources");
        assertThat(UiTestSupport.toasts(robot)).contains("Gespeichert.");
        var saved = workspace.loadDataSources().find("crm").orElseThrow();
        assertThat(saved.jdbcUrl()).isEqualTo("jdbc:postgresql://crm-db:5432/crm");
        assertThat(saved.queryTimeoutSeconds()).isEqualTo(120);
        assertThat(saved.maxRows()).isEqualTo(5000);
        assertThat(saved.maxConnections()).isEqualTo(8);
        assertThat(saved.passwordEnv()).isEqualTo("CRM_PASSWORD");
        assertThat(Files.readString(workspace.dataSourcesFile())).doesNotContain("geheim");
    }

    @Test
    @SuppressWarnings("unchecked")
    void inlineValuesAreTestedAndSaved() throws Exception {
        robot.clickOn("#addDataSource");
        type("id", "zielwerte");
        javafx.scene.control.ComboBox<com.pptupdater.core.config.SourceType> typeBox =
                robot.lookup("#ds-type").queryAs(javafx.scene.control.ComboBox.class);
        robot.interact(() -> typeBox.setValue(com.pptupdater.core.config.SourceType.INLINE));
        assertThat(robot.lookup("#ds-url").tryQuery()).isEmpty();
        javafx.scene.control.TextArea tables = robot.lookup("#ds-tables").queryAs(javafx.scene.control.TextArea.class);
        assertThat(tables.isVisible()).isTrue();

        robot.interact(() -> tables.setText("[ziele]\nfonds;ziel\nA;5,0\nB"));
        assertThat(label("tablesStatus")).isEqualTo("Zeile 4: 1 Werte, erwartet 2");
        robot.interact(() -> tables.setText("[ziele]\nfonds;ziel;stichtag\nA;5,0;2025-12-31\nB;4,2;2025-12-31"));
        assertThat(label("tablesStatus")).startsWith("Je Tabelle [Name]");

        robot.interact(() -> robot.lookup("#testConnection").queryButton().fire());
        WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS, () -> !label("testResult").startsWith("Verbinde"));
        assertThat(label("testResult")).startsWith("Verbunden: Feste Werte: 1 Tabelle(n)");
        UiTestSupport.screenshot("datasources-inline");

        robot.clickOn("#saveDataSources");
        assertThat(UiTestSupport.toasts(robot)).contains("Gespeichert.");
        var saved = workspace.loadDataSources().find("zielwerte").orElseThrow();
        assertThat(saved.effectiveType()).isEqualTo(com.pptupdater.core.config.SourceType.INLINE);
        assertThat(saved.jdbcUrl()).isNull();
        assertThat(saved.tables().get("ziele").rows()).hasSize(2);
        assertThat(Files.readString(workspace.dataSourcesFile())).contains("\"type\" : \"inline\"");
    }

    @Test
    @SuppressWarnings("unchecked")
    void csvFileIsChosenRelativeTestedAndSaved() throws Exception {
        Path csv = workspace.root().resolve("daten/export.csv");
        Files.createDirectories(csv.getParent());
        Files.writeString(csv, "Fonds;Volumen\nF001;1.234,5\nF002;99\n");
        robot.clickOn("#addDataSource");
        type("id", "export");
        javafx.scene.control.ComboBox<com.pptupdater.core.config.SourceType> typeBox =
                robot.lookup("#ds-type").queryAs(javafx.scene.control.ComboBox.class);
        robot.interact(() -> typeBox.setValue(com.pptupdater.core.config.SourceType.CSV));
        assertThat(robot.lookup("#ds-url").tryQuery()).isEmpty();
        dialogs.fileAnswers.add(csv);
        robot.interact(() -> robot.lookup("#browseFile").queryButton().fire());
        assertThat(field("file").getText()).isEqualTo("daten/export.csv");
        type("table", "volumen");

        robot.interact(() -> robot.lookup("#testConnection").queryButton().fire());
        WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS, () -> !label("testResult").startsWith("Verbinde"));
        assertThat(label("testResult")).startsWith("Verbunden: CSV-Datei: 1 Tabelle(n)");
        UiTestSupport.screenshot("datasources-file");

        robot.interact(() -> typeBox.setValue(com.pptupdater.core.config.SourceType.EXCEL));
        assertThat(robot.lookup("#ds-delimiter").tryQuery()).as("nur bei CSV").isEmpty();
        robot.interact(() -> typeBox.setValue(com.pptupdater.core.config.SourceType.CSV));

        robot.clickOn("#saveDataSources");
        assertThat(UiTestSupport.toasts(robot)).contains("Gespeichert.");
        var saved = workspace.loadDataSources().find("export").orElseThrow();
        assertThat(saved.effectiveType()).isEqualTo(com.pptupdater.core.config.SourceType.CSV);
        assertThat(saved.file().path()).isEqualTo("daten/export.csv");
        assertThat(saved.file().table()).isEqualTo("volumen");
        assertThat(saved.file().delimiter()).isNull();
    }

    @Test
    @SuppressWarnings("unchecked")
    void restSourceIsTestedAgainstLocalServerAndSaved() throws Exception {
        com.sun.net.httpserver.HttpServer server = com.sun.net.httpserver.HttpServer.create(
                new java.net.InetSocketAddress(java.net.InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/api/funds", exchange -> {
            byte[] body = "{\"items\": [{\"id\": \"F001\"}, {\"id\": \"F002\"}]}".getBytes();
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            String base = "http://127.0.0.1:" + server.getAddress().getPort() + "/api";
            robot.clickOn("#addDataSource");
            type("id", "kpi-api");
            javafx.scene.control.ComboBox<com.pptupdater.core.config.SourceType> typeBox =
                    robot.lookup("#ds-type").queryAs(javafx.scene.control.ComboBox.class);
            robot.interact(() -> typeBox.setValue(com.pptupdater.core.config.SourceType.REST));
            assertThat(field("authHeader").isDisabled()).isTrue();
            type("baseUrl", base);
            javafx.scene.control.TextArea endpoints =
                    robot.lookup("#ds-endpoints").queryAs(javafx.scene.control.TextArea.class);
            robot.interact(() -> endpoints.setText("kaputt"));
            assertThat(label("endpointsStatus")).isEqualTo("Zeile 1: erwartet name = pfad, z. B. fonds = /funds");
            robot.interact(() -> endpoints.setText("fonds = /funds | items\nkpis = /funds/:fundId/kpis | data"));
            assertThat(label("endpointsStatus")).startsWith("Je Zeile name = pfad");

            robot.interact(() -> robot.lookup("#testConnection").queryButton().fire());
            WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS, () -> !label("testResult").startsWith("Verbinde"));
            assertThat(label("testResult")).startsWith(
                    "Verbunden: REST-Schnittstelle: 1 Tabelle(n) geladen, 1 Endpunkt(e) mit Parametern erst beim Lauf");
            UiTestSupport.screenshot("datasources-rest");

            javafx.scene.control.ComboBox<com.pptupdater.core.config.RestSource.Auth> authBox =
                    robot.lookup("#ds-auth").queryAs(javafx.scene.control.ComboBox.class);
            robot.interact(() -> authBox.setValue(com.pptupdater.core.config.RestSource.Auth.HEADER));
            assertThat(field("authHeader").isDisabled()).isFalse();
            type("authHeader", "X-API-Key");
            type("passwordEnv", "KPI_TOKEN");
            type("proxy", "none");
            robot.clickOn("#saveDataSources");
            assertThat(UiTestSupport.toasts(robot)).contains("Gespeichert.");
            var saved = workspace.loadDataSources().find("kpi-api").orElseThrow();
            assertThat(saved.rest().proxy()).isEqualTo("none");
            assertThat(saved.rest().baseUrl()).isEqualTo(base);
            assertThat(saved.rest().authHeader()).isEqualTo("X-API-Key");
            assertThat(saved.rest().endpoints()).containsOnlyKeys("fonds", "kpis");
            assertThat(saved.passwordEnv()).isEqualTo("KPI_TOKEN");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void reportsUnknownDriverOnConnectionTest() throws Exception {
        type("url", "jdbc:unbekannt://x");
        robot.interact(() -> robot.lookup("#testConnection").queryButton().fire());
        WaitForAsyncUtils.waitFor(30, TimeUnit.SECONDS, () -> !label("testResult").startsWith("Verbinde"));
        assertThat(label("testResult")).endsWith("Kein JDBC-Treiber für diese URL gefunden");
    }

    @Test
    void renamingUpdatesPresentations() throws Exception {
        type("id", "fonds");
        robot.clickOn("#saveDataSources");

        assertThat(UiTestSupport.toasts(robot)).contains("Gespeichert; Verweise in 3 Präsentation(en) angepasst.");
        assertThat(workspace.usages("fonds")).containsExactly("Monatsreport Fonds", "Risikobericht Fonds (Excel)",
                "Steckbrief Fonds (Word)");
        assertThat(workspace.usages("fondsdaten")).isEmpty();
    }

    @Test
    void deletingUsedSourceAsksFirst() throws Exception {
        select(1);
        dialogs.confirmAnswer = false;
        robot.clickOn("#deleteDataSource");
        assertThat(questions).singleElement().asString()
                .startsWith("Datenquelle 'risiko' löschen? | Verwendet von: Monatsreport Fonds, Risikobericht Fonds (Excel), Steckbrief Fonds (Word).");
        assertThat(list().getItems()).hasSize(4);

        dialogs.confirmAnswer = true;
        robot.clickOn("#deleteDataSource");
        assertThat(list().getItems()).hasSize(3);
        robot.clickOn("#saveDataSources");
        assertThat(workspace.loadDataSources().find("risiko")).isEmpty();
    }

    @Test
    void invalidInputIsNotSavedAndCanBeDiscarded() throws Exception {
        type("url", "postgres://falsch");
        robot.clickOn("#saveDataSources");
        assertThat(label("dataSourcesBanner")).contains("'jdbcUrl' muss mit 'jdbc:' beginnen");
        assertThat(workspace.loadDataSources().find("fondsdaten").orElseThrow().jdbcUrl()).startsWith("jdbc:h2");

        robot.clickOn("#discardDataSources");
        assertThat(field("url").getText()).startsWith("jdbc:h2:mem:demo_fondsdaten");
    }

    @Test
    void storesPasswordInSecretStoreAndMovesItOnRename() throws Exception {
        dialogs.passwordAnswers.add("demo-geheim");
        robot.clickOn("#storePassword");
        assertThat(store.read("PPT Updater/fondsdaten")).contains("demo-geheim");
        assertThat(label("passwordStatus")).startsWith("Passwort ist in der Windows-Anmeldeinformationsverwaltung gespeichert");
        assertThat(Files.readString(workspace.dataSourcesFile())).doesNotContain("demo-geheim");

        type("id", "fonds");
        assertThat(label("passwordStatus")).as("neuer Name noch ohne Eintrag").startsWith("Kein Passwort");
        robot.clickOn("#saveDataSources");
        assertThat(store.read("PPT Updater/fonds")).contains("demo-geheim");
        assertThat(store.read("PPT Updater/fondsdaten")).isEmpty();

        robot.clickOn("#removePassword");
        assertThat(store.read("PPT Updater/fonds")).isEmpty();
    }

    @Test
    void deletingSourceRemovesStoredPassword() throws Exception {
        store.write("PPT Updater/risiko", null, "x");
        select(1);
        robot.clickOn("#deleteDataSource");
        assertThat(store.read("PPT Updater/risiko")).as("erst beim Speichern").contains("x");
        robot.clickOn("#saveDataSources");
        assertThat(store.read("PPT Updater/risiko")).isEmpty();
    }

    @Test
    void asksBeforeLeavingWorkspaceWithUnsavedChanges() throws Exception {
        type("description", "geändert");
        dialogs.saveAnswer = Dialogs.SaveChoice.CANCEL;
        robot.clickOn("#fileButton");
        robot.clickOn("#changeWorkspace");
        assertThat(questions).singleElement().asString().isEqualTo(
                "Möchten Sie die Änderungen im Arbeitsverzeichnis „Demo“ speichern? | Ungespeichert: Datenquellen.");
        assertThat(robot.lookup("#dataSourceList").tryQuery()).isPresent();

        // Datei-Ansicht bleibt nach „Abbrechen“ offen; „Speichern“ speichert und schließt
        dialogs.saveAnswer = Dialogs.SaveChoice.SAVE;
        robot.clickOn("#changeWorkspace");
        assertThat(robot.lookup("#openWorkspace").tryQuery()).isPresent();
        assertThat(workspace.loadDataSources().find("fondsdaten").orElseThrow().description()).isEqualTo("geändert");
    }

    @Test
    void dontSaveDiscardsChangesWhenLeaving() throws Exception {
        type("description", "verworfen");
        dialogs.saveAnswer = Dialogs.SaveChoice.DONT_SAVE;
        robot.clickOn("#fileButton");
        robot.clickOn("#changeWorkspace");
        assertThat(robot.lookup("#openWorkspace").tryQuery()).isPresent();
        assertThat(workspace.loadDataSources().find("fondsdaten").orElseThrow().description())
                .isNotEqualTo("verworfen");
    }
}
