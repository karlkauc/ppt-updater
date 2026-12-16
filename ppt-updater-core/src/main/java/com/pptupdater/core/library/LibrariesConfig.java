package com.pptupdater.core.library;

import static com.pptupdater.core.i18n.I18n.tr;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Inhalt der {@code libraries.json} neben der {@code datasources.json}: die Abfrage-Bibliotheken in der Reihenfolge,
 * in der kurze Referenzen gesucht werden.
 *
 * <pre>{@code
 * { "libraries": [
 *     { "id": "firma", "path": "\\\\server\\ppt\\bibliothek", "readOnly": true },
 *     { "id": "lokal", "path": "library" } ] }
 * }</pre>
 *
 * @param libraries Bibliotheken
 */
public record LibrariesConfig(List<LibraryConfig> libraries) {

    /** File name next to {@code datasources.json}. */
    public static final String FILE_NAME = "libraries.json";
    /** Former German file name, still read when there is no {@value #FILE_NAME}. */
    public static final String LEGACY_FILE_NAME = "bibliotheken.json";

    /** Folder of the default library when there is no {@value #FILE_NAME}. */
    public static final String DEFAULT_DIR = "library";
    /** Former German folder of the default library, still used when there is no {@value #DEFAULT_DIR}. */
    public static final String LEGACY_DIR = "bibliothek";

    /** ID of the default library. */
    public static final String DEFAULT_ID = "library";

    /** Without a file: the folder {@code library} next to it. */
    public static final LibrariesConfig DEFAULT = new LibrariesConfig(
            List.of(new LibraryConfig(DEFAULT_ID, DEFAULT_DIR, false, null)));

    /** Default library for the folder {@code dir}: {@code library/}, or {@code bibliothek/} if only that exists. */
    public static LibrariesConfig defaultFor(java.nio.file.Path dir) {
        String folder = com.pptupdater.core.io.LegacyNames.resolve(dir, DEFAULT_DIR, LEGACY_DIR)
                .getFileName().toString();
        return new LibrariesConfig(List.of(new LibraryConfig(DEFAULT_ID, folder, false, null)));
    }

    /** {@code true} for the implicit default library (optional: its folder may be missing). */
    public static boolean isDefault(LibraryConfig library) {
        return DEFAULT_ID.equals(library.id()) && !library.readOnly() && library.description() == null
                && (DEFAULT_DIR.equals(library.path()) || LEGACY_DIR.equals(library.path()));
    }

    private static final Pattern ID = Pattern.compile("[A-Za-z][\\w-]*");

    public LibrariesConfig {
        libraries = libraries == null ? List.of() : List.copyOf(libraries);
    }

    /** Fehler der Datei (leere oder doppelte IDs, fehlende Pfade). */
    public List<String> problems() {
        List<String> problems = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < libraries.size(); i++) {
            LibraryConfig l = libraries.get(i);
            String label = l.id() == null || l.id().isBlank() ? "#" + (i + 1) : l.id();
            if (l.id() == null || !ID.matcher(l.id()).matches()) {
                problems.add(tr("Bibliothek %s: 'id' fehlt oder ist ungültig (Buchstaben, Ziffern, - und _)", label));
            } else if (!ids.add(l.id())) {
                problems.add(tr("Bibliothek '%s' ist doppelt definiert", l.id()));
            }
            if (l.path() == null || l.path().isBlank()) {
                problems.add(tr("Bibliothek %s: 'path' fehlt", label));
            }
        }
        return problems;
    }
}
