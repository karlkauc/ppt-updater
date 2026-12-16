package com.pptupdater.core.data;

import static com.pptupdater.core.i18n.I18n.tr;

import java.util.List;
import java.util.Map;

/**
 * Gemeinsame Schnittstelle aller Datenquellen. Liefert Zeilen und Spalten für eine Abfrage.
 * Ein Connector darf eine Verbindung über mehrere Abfragen eines Laufs offen halten und
 * gibt sie in {@link #close()} frei.
 */
public interface DataSourceConnector extends AutoCloseable {

    /**
     * Führt eine lesende Abfrage aus.
     *
     * @param query      Abfrage mit Parametern als {@code :name}
     * @param parameters Werte der Laufparameter (String, LocalDate, Number)
     */
    QueryResult query(String query, Map<String, Object> parameters) throws QueryException;

    /**
     * Vorschau: wie {@link #query}, liefert aber höchstens {@code maxRows} Zeilen ohne Fehler,
     * wenn die Abfrage mehr hätte (z. B. „Abfrage testen“).
     */
    default QueryResult preview(String query, Map<String, Object> parameters, int maxRows) throws QueryException {
        QueryResult all = query(query, parameters);
        return all.rowCount() <= maxRows ? all : new QueryResult(all.columns(), all.rows().subList(0, maxRows));
    }

    /**
     * Prüft die Verbindung (F7) und liefert eine kurze Beschreibung der Quelle, z. B. „PostgreSQL 16.2“.
     *
     * @throws QueryException mit verständlicher Meldung, wenn die Quelle nicht erreichbar ist
     */
    default String testConnection() throws QueryException {
        throw new QueryException(tr("Verbindungstest wird von dieser Datenquelle nicht unterstützt"));
    }

    /**
     * Tabellen mit ihren Spalten für die Auswahl beim Schreiben von Abfragen, alphabetisch; höchstens
     * {@code maxTables} Tabellen.
     */
    default List<TableInfo> tables(int maxTables) throws QueryException {
        return List.of();
    }

    /** Bricht eine laufende Abfrage ab; darf aus einem anderen Thread aufgerufen werden. */
    default void cancel() {
    }

    @Override
    void close();
}
