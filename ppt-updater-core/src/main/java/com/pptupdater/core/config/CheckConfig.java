package com.pptupdater.core.config;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Prüfregel einer Präsentation: eine Abfrage, die Auffälligkeiten liefert. Jede Ergebniszeile ist
 * ein Befund; ohne Zeilen ist die Prüfung bestanden.
 *
 * <p>Beispiel „Risikoallokation ergibt 100 %“: {@code SELECT SUM(share) AS summe FROM risk_allocation
 * WHERE … HAVING ABS(SUM(share) - 1) > 0.0001}.
 *
 * @param name      Bezeichnung für Protokoll und Meldungen
 * @param source    ID der Datenquelle
 * @param query     Abfrage mit Parametern als {@code :name}
 * @param queryFile statt {@code query}: Datei mit der Abfrage, relativ zur Konfiguration
 * @param blocking  {@code true}: Befunde verhindern den Lauf (es wird nichts geschrieben);
 *                  {@code false} (Standard): Befunde sind Warnungen im Protokoll
 * @param libraryQuery statt {@code query}/{@code queryFile}: Abfrage aus der Abfrage-Bibliothek
 * @param arguments    nur mit {@code libraryQuery}: Zuordnung der Parameter (wie bei Bindings)
 */
public record CheckConfig(
        String name,
        String source,
        String query,
        String queryFile,
        @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean blocking,
        String libraryQuery,
        java.util.Map<String, String> arguments) {

    public CheckConfig {
        arguments = arguments == null ? java.util.Map.of()
                : java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(arguments));
    }

    /** Ohne Abfrage-Bibliothek. */
    public CheckConfig(String name, String source, String query, String queryFile, boolean blocking) {
        this(name, source, query, queryFile, blocking, null, null);
    }

    /** Als Binding ausgedrückt, damit Abfrage-Dateien und Prüfungen der Bindings mitgenutzt werden. */
    public BindingConfig asBinding() {
        return new BindingConfig(name, BindingType.TEXT, source, query, null, null, null, false, null, queryFile)
                .withQuery(query, queryFile, libraryQuery, arguments);
    }

    /** Dieselbe Prüfung mit anderer Datenquelle. */
    public CheckConfig withSource(String newSource) {
        return new CheckConfig(name, newSource, query, queryFile, blocking, libraryQuery, arguments);
    }
}
