package com.pptupdater.ui;

import java.nio.file.Path;

/** Öffnet Dateien und Ordner mit dem Standardprogramm des Systems (PowerPoint, Explorer). */
@FunctionalInterface
public interface FileOpener {

    void open(Path path);

    /** Öffnet eine Seite der Dokumentation an einer Sprungmarke; ohne eigene Umsetzung nur die Datei. */
    default void openAt(Path document, String anchor) {
        open(document);
    }
}
