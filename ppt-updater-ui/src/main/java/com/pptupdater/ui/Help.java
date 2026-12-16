package com.pptupdater.ui;

import com.pptupdater.core.i18n.I18n;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Findet die mitgelieferte Dokumentation (HTML): Handbuch und IT-Handbuch. Im Paket liegt sie über {@code jpackage --app-content} neben dem
 * Programm, beim Entwickeln im Projektordner {@code docs/}.
 */
final class Help {

    private Help() {
    }

    /** Dokumentation in der Sprache der Oberfläche. */
    static Optional<Path> documentation() {
        return find(I18n.english() ? "en.html" : "de.html");
    }

    /** IT-Handbuch (Datenflüsse, Sicherheitskonzept, Betrieb, Testnachweis) in der Sprache der Oberfläche. */
    static Optional<Path> itDocumentation() {
        return find(I18n.english() ? "it-en.html" : "it-de.html");
    }

    private static Optional<Path> find(String file) {
        return candidates().stream().map(dir -> dir.resolve(file)).filter(Files::isRegularFile).findFirst();
    }

    /** Sprungmarke des Abschnitts zu einer Seite der Oberfläche, passend zur Sprache der Dokumentation. */
    static String anchor(MainView.Page page, Path document) {
        boolean german = document.getFileName().toString().startsWith("de");
        return switch (page) {
            case RUN -> german ? "ui-ausfuehren" : "ui-run";
            case PRESENTATIONS -> german ? "ui-praesentationen" : "ui-presentations";
            case DATASOURCES -> german ? "ui-datenquellen" : "ui-datasources";
            case COLORS -> german ? "ui-farben" : "ui-colors";
            case LIBRARY -> german ? "ui-bibliothek" : "ui-library";
        };
    }

    /** Mögliche Orte des Ordners {@code docs}. */
    static List<Path> candidates() {
        List<Path> dirs = new ArrayList<>();
        String appPath = System.getProperty("jpackage.app-path");
        if (appPath != null) {
            Path exeDir = Path.of(appPath).toAbsolutePath().getParent();
            dirs.add(exeDir.resolve("docs"));
            dirs.add(exeDir.resolve("app").resolve("docs"));
            dirs.add(exeDir.resolve("lib").resolve("docs"));
            if (exeDir.getParent() != null) {
                dirs.add(exeDir.getParent().resolve("lib").resolve("docs"));
                // macOS: PPT Updater.app/Contents/MacOS/<Starter>, --app-content landet in Contents
                dirs.add(exeDir.getParent().resolve("docs"));
            }
        }
        Path cwd = Path.of("").toAbsolutePath();
        dirs.add(cwd.resolve("docs"));
        if (cwd.getParent() != null) {
            dirs.add(cwd.getParent().resolve("docs"));
        }
        return dirs;
    }
}
