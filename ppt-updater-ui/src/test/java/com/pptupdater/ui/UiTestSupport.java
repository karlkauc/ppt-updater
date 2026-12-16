package com.pptupdater.ui;

import java.nio.file.Path;
import java.util.UUID;
import java.util.prefs.Preferences;
import javafx.stage.Stage;
import org.testfx.api.FxToolkit;

/** Startet die App headless mit eigenen Einstellungen (nicht den echten Benutzereinstellungen). */
final class UiTestSupport {

    private UiTestSupport() {
    }

    /** Zuletzt gestartete App; {@link #stop} ruft ihr {@code stop()} auf (gibt globale Listener frei). */
    private static PptUpdaterApp running;

    static Preferences freshPreferences() {
        return Preferences.userRoot().node("com/pptupdater/ui-test/" + UUID.randomUUID());
    }

    static PptUpdaterApp start(Preferences prefs, Path workspace) throws Exception {
        return start(prefs, workspace, path -> { });
    }

    /** Wie {@link #start(Preferences, Path)}, aber „Datei öffnen“ geht an {@code opener} statt ans System. */
    static PptUpdaterApp start(Preferences prefs, Path workspace, FileOpener opener) throws Exception {
        return start(prefs, workspace, opener, new TestDialogs(), name -> null);
    }

    /** Mit vorgegebenen Antworten auf Rückfragen und eigenen Umgebungsvariablen. */
    static PptUpdaterApp start(Preferences prefs, Path workspace, FileOpener opener, Dialogs dialogs,
                               java.util.function.Function<String, String> environment) throws Exception {
        return start(prefs, workspace, opener, dialogs, environment,
                windowsLikeStore());
    }

    /** Zusätzlich mit eigenem Passwortspeicher. */
    static PptUpdaterApp start(Preferences prefs, Path workspace, FileOpener opener, Dialogs dialogs,
                               java.util.function.Function<String, String> environment,
                               com.pptupdater.core.secret.SecretStore store) throws Exception {
        AppSettings settings = new AppSettings(prefs);
        if (workspace != null) {
            settings.setWorkspace(workspace);
        }
        Stage stage = FxToolkit.registerPrimaryStage();
        PptUpdaterApp app = (PptUpdaterApp) FxToolkit.setupApplication(() -> new PptUpdaterApp() {
            @Override
            protected AppSettings createSettings() {
                return settings;
            }

            @Override
            protected FileOpener fileOpener() {
                return opener;
            }

            @Override
            protected Dialogs dialogs() {
                return dialogs;
            }

            @Override
            protected java.util.function.Function<String, String> environment() {
                return environment;
            }

            @Override
            protected com.pptupdater.core.secret.SecretStore secretStore() {
                return store;
            }
        });
        FxToolkit.showStage();
        running = app;
        return app;
    }

    /** Testspeicher mit der Bezeichnung des Windows-Speichers (Screenshots zeigen den echten Text). */
    static com.pptupdater.core.secret.InMemorySecretStore windowsLikeStore() {
        return new com.pptupdater.core.secret.InMemorySecretStore("Windows-Anmeldeinformationsverwaltung");
    }

    /** Texte der gerade sichtbaren Erfolgsmeldungen (Toasts). */
    static java.util.List<String> toasts(org.testfx.api.FxRobot robot) {
        org.testfx.util.WaitForAsyncUtils.waitForFxEvents();
        return robot.lookup(".toast").queryAllAs(atlantafx.base.controls.Notification.class).stream()
                .map(atlantafx.base.controls.Notification::getMessage).toList();
    }

    /** Speichert das Fenster als PNG unter build/screenshots (für Sichtprüfung und Dokumentation). */
    static Path screenshot(String name) throws Exception {
        return screenshot(name, org.testfx.util.WaitForAsyncUtils.asyncFx(() ->
                javafx.stage.Window.getWindows().getFirst().getScene()).get());
    }

    /** Hauptfenster samt offener Popups (z. B. Vorschläge der Autovervollständigung). */
    static Path screenshotWithPopups(String name) throws Exception {
        var image = org.testfx.util.WaitForAsyncUtils.asyncFx(() -> {
            javafx.stage.Window main = javafx.stage.Window.getWindows().getFirst();
            javafx.scene.image.Image base = main.getScene().snapshot(null);
            var canvas = new javafx.scene.canvas.Canvas(base.getWidth(), base.getHeight());
            var g = canvas.getGraphicsContext2D();
            g.drawImage(base, 0, 0);
            for (javafx.stage.Window w : javafx.stage.Window.getWindows()) {
                if (w instanceof javafx.stage.PopupWindow popup && popup.isShowing()) {
                    javafx.scene.image.Image p = popup.getScene().snapshot(null);
                    g.drawImage(p, popup.getX() + popup.getScene().getX() - main.getX() - main.getScene().getX(),
                            popup.getY() + popup.getScene().getY() - main.getY() - main.getScene().getY());
                }
            }
            return canvas.snapshot(null, null);
        }).get();
        return write(name, image);
    }

    /** Szene als PNG speichern (z. B. ein Dialog). */
    static Path screenshot(String name, javafx.scene.Scene scene) throws Exception {
        return write(name, org.testfx.util.WaitForAsyncUtils.asyncFx(() -> scene.snapshot(null)).get());
    }

    private static Path write(String name, javafx.scene.image.Image image) throws Exception {
        Path dir = Path.of("build", "screenshots");
        java.nio.file.Files.createDirectories(dir);
        Path file = dir.resolve(name + ".png");
        int w = (int) image.getWidth();
        int h = (int) image.getHeight();
        var out = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
        var reader = image.getPixelReader();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                out.setRGB(x, y, reader.getArgb(x, y));
            }
        }
        javax.imageio.ImageIO.write(out, "png", file.toFile());
        return file;
    }

    static void stop(Preferences prefs) throws Exception {
        if (running != null) {
            FxToolkit.cleanupApplication(running);
            running = null;
        }
        FxToolkit.cleanupStages();
        prefs.removeNode();
    }
}
