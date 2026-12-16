package com.pptupdater.core.library;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * Eine Abfrage der Abfrage-Bibliothek: eine {@code .sql}-Datei mit beschreibendem Kopf.
 *
 * @param library     ID der Bibliothek (aus {@code bibliotheken.json})
 * @param id          ID innerhalb der Bibliothek: Pfad relativ zur Bibliothek ohne {@code .sql}, mit {@code /}
 * @param file        Datei
 * @param title       Titel
 * @param description Beschreibung
 * @param source      Standard-Datenquelle; {@code null} = das Binding muss eine angeben
 * @param tags        Schlagworte für die Suche
 * @param parameters  Parameter in der Reihenfolge des Kopfs
 * @param columns     beschriebene Ergebnisspalten (optional)
 * @param sql         die Abfrage selbst (ohne Kopf)
 */
public record LibraryQuery(String library, String id, Path file, LocalizedText title, LocalizedText description,
                           String source, List<String> tags, List<LibraryParameter> parameters,
                           List<LibraryColumn> columns, String sql) {

    public LibraryQuery {
        title = title == null ? LocalizedText.EMPTY : title;
        description = description == null ? LocalizedText.EMPTY : description;
        source = source == null || source.isBlank() ? null : source.strip();
        tags = tags == null ? List.of() : List.copyOf(tags);
        parameters = parameters == null ? List.of() : List.copyOf(parameters);
        columns = columns == null ? List.of() : List.copyOf(columns);
        sql = sql == null ? "" : sql;
    }

    /** Voll qualifizierte Referenz {@code bibliothek:id}. */
    public String ref() {
        return library + ":" + id;
    }

    /** Parameter mit diesem Namen. */
    public Optional<LibraryParameter> parameter(String name) {
        return parameters.stream().filter(p -> p.name().equals(name)).findFirst();
    }

    /** Kopie mit anderer Bibliothek, ID und Datei (Duplizieren, Umbenennen). */
    public LibraryQuery withLocation(String newLibrary, String newId, Path newFile) {
        return new LibraryQuery(newLibrary, newId, newFile, title, description, source, tags, parameters, columns,
                sql);
    }
}
