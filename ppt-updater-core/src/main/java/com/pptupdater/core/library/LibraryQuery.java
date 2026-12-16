package com.pptupdater.core.library;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * A query of the query library: an {@code .sql} file with a descriptive header.
 *
 * @param library     id of the library (from {@code libraries.json})
 * @param id          id within the library: path relative to the library without {@code .sql}, with {@code /}
 * @param file        file
 * @param title       title
 * @param description description
 * @param source      default data source; {@code null} = the binding has to name one
 * @param tags        keywords for the search
 * @param parameters  parameters in the order of the header
 * @param columns     described result columns (optional)
 * @param sql         the query itself (without header)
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

    /** Voll qualifizierte Referenz {@code library:id}. */
    public String ref() {
        return library + ":" + id;
    }

    /** Parameter with this name. */
    public Optional<LibraryParameter> parameter(String name) {
        return parameters.stream().filter(p -> p.name().equals(name)).findFirst();
    }

    /** Copy with a different library, id and file (duplicate, rename). */
    public LibraryQuery withLocation(String newLibrary, String newId, Path newFile) {
        return new LibraryQuery(newLibrary, newId, newFile, title, description, source, tags, parameters, columns,
                sql);
    }
}
