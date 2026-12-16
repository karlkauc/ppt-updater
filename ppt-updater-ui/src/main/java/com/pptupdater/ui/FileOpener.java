package com.pptupdater.ui;

import java.nio.file.Path;

/** Opens files and folders with the default program of the system (PowerPoint, Explorer). */
@FunctionalInterface
public interface FileOpener {

    void open(Path path);

    /** Opens a page of the documentation at an anchor; without an own implementation just the file. */
    default void openAt(Path document, String anchor) {
        open(document);
    }
}
