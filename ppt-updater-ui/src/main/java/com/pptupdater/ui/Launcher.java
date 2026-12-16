package com.pptupdater.ui;

import java.io.IOException;
import java.nio.file.Path;
import javafx.application.Application;

/**
 * Start class for the executable JAR and the Windows launcher. It deliberately does not extend
 * {@link Application}, so that JavaFX also starts from the class path (without module path).
 */
public final class Launcher {

    /** From this size on the log file is rotated (one previous file is kept). */
    static final long MAX_LOG_SIZE = 5L * 1024 * 1024;

    private Launcher() {
    }

    public static void main(String[] args) {
        com.pptupdater.core.net.SystemProxy.enable();
        configureLogging(logFile());
        org.slf4j.LoggerFactory.getLogger(Launcher.class).info("PPT Updater {} gestartet (Java {}, {} {})",
                com.pptupdater.core.PptUpdater.VERSION, System.getProperty("java.version"),
                System.getProperty("os.name"), System.getProperty("os.version"));
        Thread.setDefaultUncaughtExceptionHandler((thread, e) ->
                org.slf4j.LoggerFactory.getLogger(Launcher.class).error("Unerwarteter Fehler in {}", thread.getName(), e));
        Application.launch(PptUpdaterApp.class, args);
    }

    /** Log file: on Windows %LOCALAPPDATA%\PPT Updater\logs, otherwise ~/.local/state/ppt-updater/logs. */
    static Path logFile() {
        String localAppData = System.getenv("LOCALAPPDATA");
        Path dir = localAppData != null
                ? Path.of(localAppData, "PPT Updater", "logs")
                : Path.of(System.getProperty("user.home"), ".local", "state", "ppt-updater", "logs");
        return dir.resolve("ppt-updater.log");
    }

    /** Writes the log to a file; on problems it stays on the console. */
    static void configureLogging(Path file) {
        System.setProperty("org.slf4j.simpleLogger.defaultLogLevel", "info");
        System.setProperty("org.slf4j.simpleLogger.log.org.apache.poi", "error");
        System.setProperty("org.slf4j.simpleLogger.showDateTime", "true");
        System.setProperty("org.slf4j.simpleLogger.dateTimeFormat", "yyyy-MM-dd HH:mm:ss");
        try {
            // append instead of overwrite (the log of an aborted session is kept) and also
            // rotate while running; SimpleLogger writes to System.err, which is redirected here
            System.setErr(new java.io.PrintStream(new RollingLog(file, MAX_LOG_SIZE), true,
                    java.nio.charset.StandardCharsets.UTF_8));
            System.setProperty("org.slf4j.simpleLogger.logFile", "System.err");
        } catch (IOException e) {
            System.err.println("Log-Datei nicht nutzbar (" + e.getMessage() + "); Log auf der Konsole");
        }
    }
}
