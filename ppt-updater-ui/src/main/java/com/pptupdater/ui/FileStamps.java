package com.pptupdater.ui;

import static com.pptupdater.core.i18n.I18n.tr;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Objects;

/**
 * Erkennt, ob eine Datei seit dem Laden von jemand anderem geändert wurde (z. B. ein Kollege auf demselben
 * Netzlaufwerk), damit Speichern dessen Änderungen nicht unbemerkt überschreibt.
 */
final class FileStamps {

    private FileStamps() {
    }

    /** Zeitpunkt der letzten Änderung; {@code null}, wenn die Datei fehlt. */
    static FileTime of(Path file) {
        try {
            return Files.exists(file) ? Files.getLastModifiedTime(file) : null;
        } catch (IOException e) {
            return null;
        }
    }

    /** true, wenn sich die Datei seit {@code loaded} geändert hat. */
    static boolean changedSince(Path file, FileTime loaded) {
        return !Objects.equals(of(file), loaded);
    }

    /** Rückfrage vor dem Überschreiben; {@code true} = trotzdem speichern. */
    static boolean confirmOverwrite(Dialogs dialogs, String what) {
        return dialogs.confirm(tr("%s wurde inzwischen geändert", what),
                tr("%s wurde seit dem Laden außerhalb dieses Fensters geändert, z. B. von jemand anderem im selben"
                        + " Arbeitsverzeichnis. Überschreiben verwirft diese Änderungen; mit „Abbrechen“ und dann"
                        + " „Verwerfen“ wird der neue Stand geladen.", what), tr("Überschreiben"));
    }
}
