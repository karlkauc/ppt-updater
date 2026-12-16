package com.pptupdater.ui;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Öffnet Dateien und Ordner mit dem Programm des Systems: unter Windows über die Shell wie ein Doppelklick
 * (Ordner im Explorer, .pptx in PowerPoint), unter macOS mit {@code open}, unter Linux mit {@code xdg-open}.
 *
 * <p>Nicht über {@code HostServices.showDocument}: das gibt unter Windows auch Dateien und Ordner an den Browser.
 */
final class SystemFileOpener {

    private static final Logger LOG = LoggerFactory.getLogger(SystemFileOpener.class);

    private SystemFileOpener() {
    }

    /** Befehl zum Öffnen für das Betriebssystem ({@code os.name}). */
    static List<String> command(String osName, Path path) {
        String os = osName.toLowerCase(Locale.ROOT);
        String target = path.toAbsolutePath().normalize().toString();
        if (os.startsWith("windows")) {
            // Ordner: Explorer; Dateien: Standardprogramm (wie Doppelklick), ohne Umweg über cmd und dessen Sonderzeichen
            return Files.isDirectory(path) ? List.of("explorer.exe", target)
                    : List.of("rundll32.exe", "url.dll,FileProtocolHandler", target);
        }
        if (os.startsWith("mac")) {
            return List.of("open", target);
        }
        return List.of("xdg-open", target);
    }

    /**
     * Öffnet im Hintergrund. Unter Windows zuerst über die Shell ({@link java.awt.Desktop#open}, wie ein Doppelklick),
     * sonst bzw. ersatzweise mit dem Befehl aus {@link #command}. Fehler meldet {@code onError}.
     */
    static void open(Path path, Consumer<String> onError) {
        String os = System.getProperty("os.name", "");
        List<String> command = command(os, path);
        Thread thread = new Thread(() -> {
            if (os.toLowerCase(Locale.ROOT).startsWith("windows") && openWithShell(path)) {
                return;
            }
            try {
                new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD)
                        .start();
            } catch (IOException e) {
                LOG.warn("Öffnen fehlgeschlagen: {}", command, e);
                onError.accept(e.getMessage());
            }
        }, "ppt-updater-oeffnen");
        thread.setDaemon(true);
        thread.start();
    }

    private static boolean openWithShell(Path path) {
        try {
            if (!java.awt.GraphicsEnvironment.isHeadless() && java.awt.Desktop.isDesktopSupported()
                    && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.OPEN)) {
                java.awt.Desktop.getDesktop().open(path.toFile());
                return true;
            }
        } catch (IOException | RuntimeException e) {
            LOG.info("Öffnen über die Shell nicht möglich, versuche Explorer: {}", e.getMessage());
        }
        return false;
    }
}
