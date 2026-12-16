package com.pptupdater.ui;

import java.io.IOException;
import java.nio.file.Path;
import javafx.application.Application;

/**
 * Startklasse für das ausführbare JAR und den Windows-Starter. Sie erbt bewusst nicht von
 * {@link Application}, damit JavaFX auch vom Klassenpfad (ohne Modulpfad) startet.
 */
public final class Launcher {

    /** Ab dieser Größe wird die Log-Datei gewechselt (eine Vorgängerdatei bleibt erhalten). */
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

    /** Log-Datei: unter Windows %LOCALAPPDATA%\PPT Updater\logs, sonst ~/.local/state/ppt-updater/logs. */
    static Path logFile() {
        String localAppData = System.getenv("LOCALAPPDATA");
        Path dir = localAppData != null
                ? Path.of(localAppData, "PPT Updater", "logs")
                : Path.of(System.getProperty("user.home"), ".local", "state", "ppt-updater", "logs");
        return dir.resolve("ppt-updater.log");
    }

    /** Schreibt das Log in eine Datei; bei Problemen bleibt es auf der Konsole. */
    static void configureLogging(Path file) {
        System.setProperty("org.slf4j.simpleLogger.defaultLogLevel", "info");
        System.setProperty("org.slf4j.simpleLogger.log.org.apache.poi", "error");
        System.setProperty("org.slf4j.simpleLogger.showDateTime", "true");
        System.setProperty("org.slf4j.simpleLogger.dateTimeFormat", "yyyy-MM-dd HH:mm:ss");
        try {
            // anhängen statt überschreiben (das Log einer abgebrochenen Sitzung bleibt erhalten) und auch
            // während der Laufzeit wechseln; SimpleLogger schreibt nach System.err, das hierher umgeleitet wird
            System.setErr(new java.io.PrintStream(new RollingLog(file, MAX_LOG_SIZE), true,
                    java.nio.charset.StandardCharsets.UTF_8));
            System.setProperty("org.slf4j.simpleLogger.logFile", "System.err");
        } catch (IOException e) {
            System.err.println("Log-Datei nicht nutzbar (" + e.getMessage() + "); Log auf der Konsole");
        }
    }
}
