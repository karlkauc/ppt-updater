package com.pptupdater.core.data;

import java.util.Map;

/**
 * Lädt die Daten einer Quelle ohne eigene Datenbank als Tabellen in eine H2-Datenbank im Speicher
 * ({@link TabularConnector}).
 */
@FunctionalInterface
public interface TableLoader {

    /**
     * Wird vor jeder Abfrage aufgerufen und legt die Tabellen an, die die Abfrage braucht.
     *
     * @param query      die folgende Abfrage; {@code null} beim Verbindungstest und für die Tabellenliste
     * @param parameters Werte der Laufparameter
     * @param writer     schreibt Tabellen in die Datenbank
     */
    void load(String query, Map<String, Object> parameters, H2TableWriter writer) throws QueryException;

    /** Bricht ein laufendes Laden ab (aus einem anderen Thread). */
    default void cancel() {
    }

    /** Tabellen, die nicht von Parametern abhängen. */
    @FunctionalInterface
    interface Tables {
        /** Liest alle Tabellen, je Name eine. */
        Map<String, QueryResult> read() throws QueryException;
    }

    /** Lädt die Tabellen beim ersten Aufruf und danach nicht mehr. */
    static TableLoader once(Tables tables) {
        return new TableLoader() {
            private boolean loaded;

            @Override
            public void load(String query, Map<String, Object> parameters, H2TableWriter writer)
                    throws QueryException {
                if (!loaded) {
                    for (var entry : tables.read().entrySet()) {
                        writer.write(entry.getKey(), entry.getValue());
                    }
                    loaded = true;
                }
            }
        };
    }
}
