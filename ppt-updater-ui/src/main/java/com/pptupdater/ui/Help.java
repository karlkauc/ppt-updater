package com.pptupdater.ui;

import com.pptupdater.core.i18n.I18n;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Finds the bundled documentation (HTML pages in {@code docs/en} and {@code docs/de}): user manual and IT handbook.
 * In the package it lies next to the program ({@code jpackage --app-content}), during development in the project
 * folder {@code docs/}.
 */
final class Help {

    private Help() {
    }

    /** Start page of the manual in the language of the user interface. */
    static Optional<Path> documentation() {
        return find("index.html");
    }

    /** IT handbook (data flows, security concept, operation, test evidence) in the language of the user interface. */
    static Optional<Path> itDocumentation() {
        return find("it-handbook.html");
    }

    /** Page of the manual that describes the pages of the user interface (target of F1). */
    static Optional<Path> uiDocumentation() {
        return find("user-interface.html");
    }

    private static Optional<Path> find(String page) {
        String lang = I18n.english() ? "en" : "de";
        return candidates().stream().map(dir -> dir.resolve(lang).resolve(page)).filter(Files::isRegularFile)
                .findFirst();
    }

    /** Anchor of the section about a page of the user interface, matching the language of the document. */
    static String anchor(MainView.Page page, Path document) {
        boolean german = document.getParent() != null && document.getParent().getFileName().toString().equals("de");
        return switch (page) {
            case RUN -> german ? "ui-ausfuehren" : "ui-run";
            case PRESENTATIONS -> "ui-presentations";
            case DATASOURCES -> german ? "ui-datenquellen" : "ui-datasources";
            case COLORS -> german ? "ui-farben" : "ui-colors";
            case LIBRARY -> german ? "ui-bibliothek" : "ui-library";
        };
    }

    /** Possible locations of the folder {@code docs}. */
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
                // macOS: PPT Updater.app/Contents/MacOS/<Starter>, --app-content ends up in Contents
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
