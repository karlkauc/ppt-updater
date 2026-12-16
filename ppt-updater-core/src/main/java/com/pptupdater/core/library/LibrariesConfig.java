package com.pptupdater.core.library;

import static com.pptupdater.core.i18n.I18n.tr;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Inhalt der {@code bibliotheken.json} neben der {@code datasources.json}: die Abfrage-Bibliotheken in der Reihenfolge,
 * in der kurze Referenzen gesucht werden.
 *
 * <pre>{@code
 * { "libraries": [
 *     { "id": "firma", "path": "\\\\server\\ppt\\bibliothek", "readOnly": true },
 *     { "id": "lokal", "path": "bibliothek" } ] }
 * }</pre>
 *
 * @param libraries Bibliotheken
 */
public record LibrariesConfig(List<LibraryConfig> libraries) {

    /** Dateiname neben der {@code datasources.json}. */
    public static final String FILE_NAME = "bibliotheken.json";

    /** Ordner der Standard-Bibliothek, wenn es keine {@code bibliotheken.json} gibt. */
    public static final String DEFAULT_DIR = "bibliothek";

    /** ID der Standard-Bibliothek. */
    public static final String DEFAULT_ID = "bibliothek";

    /** Ohne Datei: der Ordner {@code bibliothek} daneben. */
    public static final LibrariesConfig DEFAULT = new LibrariesConfig(
            List.of(new LibraryConfig(DEFAULT_ID, DEFAULT_DIR, false, null)));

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
