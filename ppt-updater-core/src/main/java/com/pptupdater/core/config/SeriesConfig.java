package com.pptupdater.core.config;

import java.util.List;

/**
 * Serienlauf (F20): erzeugt aus einer Vorlage eine Präsentation je Wert eines Laufparameters,
 * z. B. ein Deck je Fonds.
 *
 * @param parameter Laufparameter, der durchlaufen wird (muss im Ausgabemuster vorkommen)
 * @param values    feste Liste der Werte; alternativ zu {@code source}/{@code query}
 * @param source    Datenquelle für die Werte-Abfrage
 * @param query     Abfrage, deren erste Spalte die Werte liefert, z. B. {@code SELECT fund_id FROM fund}
 * @param queryFile statt {@code query}: Datei mit der Abfrage, relativ zur Konfiguration
 * @param libraryQuery statt {@code query}/{@code queryFile}: Abfrage aus der Abfrage-Bibliothek
 * @param arguments    nur mit {@code libraryQuery}: Zuordnung der Parameter (wie bei Bindings)
 */
public record SeriesConfig(String parameter, List<String> values, String source, String query, String queryFile,
                           String libraryQuery, java.util.Map<String, String> arguments) {

    public SeriesConfig {
        values = values == null ? List.of() : List.copyOf(values);
        arguments = arguments == null ? java.util.Map.of()
                : java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(arguments));
    }

    /** Serie ohne Abfrage-Bibliothek. */
    public SeriesConfig(String parameter, List<String> values, String source, String query, String queryFile) {
        this(parameter, values, source, query, queryFile, null, null);
    }

    /** Serie ohne Abfrage-Datei. */
    public SeriesConfig(String parameter, List<String> values, String source, String query) {
        this(parameter, values, source, query, null);
    }

    /** Werte kommen aus einer Abfrage (direkt oder aus einer Datei). */
    public boolean hasQuery() {
        return query != null && !query.isBlank() || hasQueryFile() || hasLibraryQuery();
    }

    public boolean hasLibraryQuery() {
        return libraryQuery != null && !libraryQuery.isBlank();
    }

    /** Als Binding ausgedrückt, damit die Abfrage wie bei Bindings aufgelöst wird. */
    public BindingConfig asBinding() {
        return new BindingConfig("series", BindingType.TEXT, source, query, null, null, null, false, null, queryFile)
                .withQuery(query, queryFile, libraryQuery, arguments);
    }

    public boolean hasQueryFile() {
        return queryFile != null && !queryFile.isBlank();
    }

    /** Dieselbe Serie mit anderer Datenquelle. */
    public SeriesConfig withSource(String newSource) {
        return new SeriesConfig(parameter, values, newSource, query, queryFile, libraryQuery, arguments);
    }
}
