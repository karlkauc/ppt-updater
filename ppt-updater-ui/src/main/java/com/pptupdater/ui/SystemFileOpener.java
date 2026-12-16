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
 * Opens files and folders with the program of the system: on Windows via the shell like a double-click
 * (folders in the Explorer, .pptx in PowerPoint), on macOS with {@code open}, on Linux with {@code xdg-open}.
 *
 * <p>Not via {@code HostServices.showDocument}: on Windows that also passes files and folders to the browser.
 */
final class SystemFileOpener {

    private static final Logger LOG = LoggerFactory.getLogger(SystemFileOpener.class);

    private SystemFileOpener() {
    }

    /** Command for opening for the operating system ({@code os.name}). */
    static List<String> command(String osName, Path path) {
        String os = osName.toLowerCase(Locale.ROOT);
        String target = path.toAbsolutePath().normalize().toString();
        if (os.startsWith("windows")) {
            // folders: Explorer; files: default program (like a double-click), without going through cmd and its special characters
            return Files.isDirectory(path) ? List.of("explorer.exe", target)
                    : List.of("rundll32.exe", "url.dll,FileProtocolHandler", target);
        }
        if (os.startsWith("mac")) {
            return List.of("open", target);
        }
        return List.of("xdg-open", target);
    }

    /**
     * Opens in the background. On Windows first via the shell ({@link java.awt.Desktop#open}, like a double-click),
     * otherwise or as a fallback with the command from {@link #command}. Errors are reported to {@code onError}.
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
