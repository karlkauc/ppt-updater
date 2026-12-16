package com.pptupdater.ui;

import static com.pptupdater.core.i18n.I18n.tr;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Objects;

/**
 * Detects whether a file was changed by someone else since it was loaded (e.g. a colleague on the same
 * network drive), so that saving does not silently overwrite their changes.
 */
final class FileStamps {

    private FileStamps() {
    }

    /** Time of the last change; {@code null} if the file is missing. */
    static FileTime of(Path file) {
        try {
            return Files.exists(file) ? Files.getLastModifiedTime(file) : null;
        } catch (IOException e) {
            return null;
        }
    }

    /** true if the file has changed since {@code loaded}. */
    static boolean changedSince(Path file, FileTime loaded) {
        return !Objects.equals(of(file), loaded);
    }

    /** Question before overwriting; {@code true} = save anyway. */
    static boolean confirmOverwrite(Dialogs dialogs, String what) {
        return dialogs.confirm(tr("%s wurde inzwischen geändert", what),
                tr("%s wurde seit dem Laden außerhalb dieses Fensters geändert, z. B. von jemand anderem im selben"
                        + " Arbeitsverzeichnis. Überschreiben verwirft diese Änderungen; mit „Abbrechen“ und dann"
                        + " „Verwerfen“ wird der neue Stand geladen.", what), tr("Überschreiben"));
    }
}
