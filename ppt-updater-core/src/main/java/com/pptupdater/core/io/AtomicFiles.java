package com.pptupdater.core.io;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFileAttributeView;
import java.util.UUID;

/**
 * Schreibt Dateien atomar: erst in eine temporäre Datei im Zielordner, dann umbenennen – es entsteht nie eine halbe
 * Datei.
 *
 * <p>Rechte: Die temporäre Datei wird wie jede neue Datei angelegt (nicht mit {@link Files#createTempFile}, das unter
 * Linux/macOS {@code rw-------} setzt). So gelten {@code umask} und vererbte Standard-ACLs des Ordners, und andere
 * Benutzer – z. B. ein WebDAV- oder Dateiserver – können die Ausgabe lesen. Ersetzt die Datei eine vorhandene, übernimmt
 * sie deren Rechte. Unter Windows gibt es keine POSIX-Rechte; dort ändert sich nichts.
 */
public final class AtomicFiles {

    /** Schreibt den Inhalt in den Strom. */
    @FunctionalInterface
    public interface Content {
        void write(OutputStream out) throws IOException;
    }

    private AtomicFiles() {
    }

    /**
     * Schreibt {@code target} atomar; legt fehlende Ordner an.
     *
     * @param target  Zieldatei
     * @param content schreibt den Inhalt
     * @throws IOException beim Schreiben oder Umbenennen
     */
    public static void write(Path target, Content content) throws IOException {
        Path dir = target.toAbsolutePath().getParent();
        Files.createDirectories(dir);
        Path tmp = dir.resolve(".ppt-updater-" + UUID.randomUUID() + ".tmp");
        try {
            try (OutputStream out = Files.newOutputStream(tmp, StandardOpenOption.CREATE_NEW,
                    StandardOpenOption.WRITE)) {
                content.write(out);
            }
            keepPermissions(target, tmp);
            try {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    /** Übernimmt die POSIX-Rechte einer vorhandenen Zieldatei (sonst bleiben die einer neuen Datei). */
    private static void keepPermissions(Path target, Path tmp) throws IOException {
        PosixFileAttributeView view = Files.getFileAttributeView(target, PosixFileAttributeView.class);
        if (view != null && Files.isRegularFile(target)) {
            Files.setPosixFilePermissions(tmp, view.readAttributes().permissions());
        }
    }
}
