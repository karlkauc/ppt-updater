package com.pptupdater.ui;

import com.pptupdater.core.i18n.I18n;
import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.PptUpdater;
import com.pptupdater.core.secret.PasswordResolver;
import com.pptupdater.core.secret.SecretStore;
import com.pptupdater.core.workspace.Workspace;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Executor;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;

/** JavaFX application. Starts with the most recently used workspace or the start screen. */
public class PptUpdaterApp extends Application {

    private AppSettings settings;
    private Stage stage;
    private MainView mainView;
    private ThemeManager theme;
    private final StackPane root = new StackPane();
    private final javafx.beans.property.BooleanProperty ribbonCollapsed =
            new javafx.beans.property.SimpleBooleanProperty();
    private Backstage backstage;
    /** Start screen while no workspace is open. */
    private Backstage welcome;

    /** For tests: own preferences instead of the user preferences. */
    protected AppSettings createSettings() {
        return new AppSettings();
    }

    @Override
    public void start(Stage primaryStage) {
        settings = createSettings();
        I18n.use(settings.language());
        theme = new ThemeManager(settings);
        stage = primaryStage;
        ribbonCollapsed.set(settings.ribbonCollapsed());
        ribbonCollapsed.addListener((o, a, c) -> settings.setRibbonCollapsed(c));

        WindowState window = WindowState.fit(settings.window().orElse(null),
                javafx.stage.Screen.getScreens().stream().map(javafx.stage.Screen::getVisualBounds).toList());
        Scene scene = new Scene(root, window.width(), window.height());
        stage.setX(window.x());
        stage.setY(window.y());
        stage.setMaximized(window.maximized());
        scene.getStylesheets().add(PptUpdaterApp.class.getResource("app.css").toExternalForm());
        stage.setTitle("PPT Updater");
        // all sizes: depending on scaling, Windows takes 16-48 px for title bar and taskbar
        stage.getIcons().setAll(Branding.windowIcons());
        stage.setMinWidth(900);
        stage.setMinHeight(600);
        stage.setScene(scene);

        settings.workspace().filter(Files::isDirectory).ifPresentOrElse(this::openWorkspace, this::showWelcome);
        // closing with unsaved changes only after asking
        stage.setOnCloseRequest(e -> {
            if (!leaveAllowed()) {
                e.consume();
                return;
            }
            saveWindowState();
        });
        stage.show();
    }

    /**
     * Opens files with the default program (on Windows e.g. PowerPoint or Explorer); only the help with an
     * anchor goes to the browser.
     */
    protected FileOpener fileOpener() {
        return new FileOpener() {
            @Override
            public void open(Path path) {
                SystemFileOpener.open(path, message -> org.slf4j.LoggerFactory.getLogger(PptUpdaterApp.class).warn("{} nicht geöffnet: {}", path, message));
            }

            @Override
            public void openAt(Path document, String anchor) {
                getHostServices().showDocument(document.toUri() + "#" + anchor);
            }
        };
    }

    /** Runs in the background so that the user interface stays responsive. */
    protected Executor executor() {
        return command -> {
            Thread thread = new Thread(command, "ppt-updater-lauf");
            thread.setDaemon(true);
            thread.start();
        };
    }

    /** Questions to the user. */
    protected Dialogs dialogs() {
        return Dialogs.javafx(stage);
    }

    /** Password store (on Windows the Credential Manager). */
    protected SecretStore secretStore() {
        return SecretStore.system();
    }

    /** Environment variables (passwords of the data sources). */
    protected java.util.function.Function<String, String> environment() {
        return System::getenv;
    }

    /** Remember window size and position (for a maximized window the size before). */
    void saveWindowState() {
        if (stage == null || stage.isIconified()) {
            return;
        }
        WindowState previous = settings.window().orElse(null);
        if (stage.isMaximized() && previous != null) {
            settings.setWindow(new WindowState(previous.x(), previous.y(), previous.width(), previous.height(), true));
        } else {
            settings.setWindow(new WindowState(stage.getX(), stage.getY(), stage.getWidth(), stage.getHeight(),
                    stage.isMaximized()));
        }
    }

    @Override
    public void stop() {
        if (theme != null) {
            theme.dispose();
        }
    }

    /** Start screen without a workspace (Backstage "Start" without Back). */
    void showWelcome() {
        showWelcome(Backstage.Section.HOME);
    }

    private void showWelcome(Backstage.Section section) {
        mainView = null;
        backstage = null;
        stage.setTitle("PPT Updater");
        welcome = new Backstage(null, settings.recentWorkspaces(), new Backstage.Actions(
                this::openWorkspace, this::createDemo, null, null, fileOpener(), this::switchLanguage), theme,
                ribbonCollapsed, section);
        root.getChildren().setAll(welcome);
    }

    /**
     * Switch the language immediately: the user interface is rebuilt in the new language; page, selected
     * presentation and open File view stay. Unsaved changes are saved or discarded first, as when closing;
     * not possible during a run.
     */
    void switchLanguage(I18n.Language language) {
        if (language.resolved() == I18n.current()) {
            settings.setLanguage(language);
            return;
        }
        if (mainView != null && mainView.isRunning()) {
            dialogs().inform(tr("Sprache nicht umgeschaltet"),
                    tr("Ein Lauf ist noch nicht beendet. Die Sprache lässt sich danach umschalten."));
            restoreLanguageChoice();
            return;
        }
        if (!leaveAllowed()) {
            restoreLanguageChoice();
            return;
        }
        settings.setLanguage(language);
        I18n.force(language);
        if (mainView == null) {
            showWelcome(welcome != null ? welcome.section() : Backstage.Section.HOME);
            return;
        }
        Backstage.Section section = backstage != null ? backstage.section() : null;
        MainView.Page page = mainView.current();
        openWorkspace(mainView.workspace().root());
        if (mainView != null) {
            mainView.show(page);
            if (section != null) {
                showBackstage(section);
            }
            mainView.toasts().success(tr("Sprache: %s", StatusBar.label(language)));
        }
    }

    /** Reset the language choice in status bar and options to the saved setting. */
    private void restoreLanguageChoice() {
        if (mainView != null) {
            mainView.statusBar().showLanguage(settings.language());
        }
        Backstage shown = backstage != null ? backstage : mainView == null ? welcome : null;
        if (shown != null) {
            shown.show(shown.section());
        }
    }

    /** Open the File view on top of the main window. */
    void showBackstage(Backstage.Section section) {
        if (mainView == null) {
            return;
        }
        closeBackstage();
        mainView.keyTips().hide();
        backstage = new Backstage(mainView.workspace().root(), settings.recentWorkspaces(), new Backstage.Actions(
                this::switchWorkspace, this::switchToDemo, this::closeWorkspace, this::closeBackstage,
                fileOpener(), this::switchLanguage), theme, ribbonCollapsed, section);
        root.getChildren().add(1, backstage);
        backstage.focusTarget().requestFocus();
    }

    void closeBackstage() {
        if (backstage != null) {
            root.getChildren().remove(backstage);
            backstage = null;
        }
    }

    /**
     * true if the workspace may be left or the window closed. With unsaved changes the app asks like
     * Office: Save, Don't Save or Cancel.
     */
    private boolean leaveAllowed() {
        if (mainView == null || !mainView.hasUnsavedChanges()) {
            return true;
        }
        String name = mainView.workspace().root().getFileName() != null
                ? mainView.workspace().root().getFileName().toString() : mainView.workspace().root().toString();
        return switch (dialogs().askSave(tr("Möchten Sie die Änderungen im Arbeitsverzeichnis „%s“ speichern?", name),
                tr("Ungespeichert: %s.", mainView.unsavedDescription()))) {
            case SAVE -> {
                boolean saved = mainView.saveAll();
                if (!saved) {
                    closeBackstage();
                }
                yield saved;
            }
            case DONT_SAVE -> true;
            case CANCEL -> false;
        };
    }

    private void switchWorkspace(Path dir) {
        if (leaveAllowed()) {
            openWorkspace(dir);
        }
    }

    private void switchToDemo(Path dir) {
        if (leaveAllowed()) {
            createDemo(dir);
        }
    }

    private void closeWorkspace() {
        if (leaveAllowed()) {
            showWelcome();
        }
    }

    void openWorkspace(Path dir) {
        try {
            Workspace ws = Workspace.open(dir);
            settings.setWorkspace(ws.root());
            mainView = new MainView(ws, settings, fileOpener(), executor(), dialogs(),
                    new PasswordResolver(environment(), secretStore()), theme, ribbonCollapsed, this::showBackstage,
                    this::switchLanguage);
            backstage = null;
            welcome = null;
            stage.setTitle("PPT Updater – " + (ws.root().getFileName() != null ? ws.root().getFileName()
                    : ws.root()));
            mainView.keyTips().setActive(() -> backstage == null);
            root.getChildren().setAll(mainView, mainView.keyTips().layer(), mainView.toasts().layer());
        } catch (IOException e) {
            error(tr("Arbeitsverzeichnis kann nicht geöffnet werden"), e.getMessage());
            showWelcome();
        }
    }

    void createDemo(Path dir) {
        try {
            Path root = DemoWorkspace.create(dir).root();
            // old inputs (e.g. a wrong fund) would override the suggested values of the demo
            settings.clearLastParameters(DemoWorkspace.PRESENTATION_ID);
            openWorkspace(root);
        } catch (IOException e) {
            error(tr("Demo konnte nicht angelegt werden"), e.getMessage());
        }
    }

    private void error(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR, message);
        alert.initOwner(stage);
        alert.setHeaderText(title);
        alert.showAndWait();
    }
}
