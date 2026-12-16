package com.pptupdater.core.run;

import java.util.List;

/**
 * Ergebnis einer Prüfregel.
 *
 * @param name       Bezeichnung der Prüfung
 * @param status     OK (bestanden), Warnung (Befunde, nicht blockierend) oder Fehler (blockierend bzw. Abfrage
 *                   fehlgeschlagen)
 * @param blocking   ob Befunde den Lauf verhindern
 * @param source     Datenquelle
 * @param query      ausgeführte Abfrage
 * @param rows       Anzahl der Befunde (Ergebniszeilen), falls die Abfrage lief
 * @param durationMs Dauer
 * @param messages   Befunde bzw. Fehlermeldung
 * @param libraryQuery Bibliotheks-Abfrage ({@code bibliothek:id}), falls die Abfrage aus der Bibliothek kam
 * @param querySha256  Prüfsumme des SQL-Texts der Bibliotheks-Abfrage
 */
public record CheckResult(
        String name,
        BindingStatus status,
        boolean blocking,
        String source,
        String query,
        Integer rows,
        long durationMs,
        List<String> messages,
        String libraryQuery,
        String querySha256) {

    /** Ohne Bibliotheks-Abfrage. */
    public CheckResult(String name, BindingStatus status, boolean blocking, String source, String query, Integer rows,
                       long durationMs, List<String> messages) {
        this(name, status, blocking, source, query, rows, durationMs, messages, null, null);
    }

    /** Kopie mit Angaben zur Bibliotheks-Abfrage. */
    public CheckResult withLibrary(String ref, String sha256) {
        return new CheckResult(name, status, blocking, source, query, rows, durationMs, messages, ref, sha256);
    }

    public CheckResult {
        messages = messages == null ? List.of() : List.copyOf(messages);
    }
}
