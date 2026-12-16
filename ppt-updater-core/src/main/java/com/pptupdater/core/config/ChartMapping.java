package com.pptupdater.core.config;

import java.util.List;

/**
 * Zuordnung von Ergebnisspalten zu einem Chart.
 *
 * <p>Zwei Formen:
 * <ul>
 *   <li><strong>Breit:</strong> {@code series} nennt je Reihe eine Spalte. Hat der Chart weniger Reihen,
 *       werden Reihen ergänzt und nach der Spalte benannt.</li>
 *   <li><strong>Lang:</strong> {@code seriesColumn} liefert den Namen der Reihe, {@code valueColumn} den Wert
 *       (eine Zeile je Kategorie und Reihe). Die Reihen entstehen aus den Daten, in der Reihenfolge ihres
 *       ersten Auftretens; ihre Namen kommen aus den Daten.</li>
 * </ul>
 *
 * @param category     Spalte, die die Kategorien (X-Achse, Tortenstücke) liefert
 * @param series       breite Form: Spalten, die je eine Datenreihe liefern, in der Reihenfolge des Charts
 * @param seriesColumn lange Form: Spalte mit dem Namen der Reihe
 * @param valueColumn  lange Form: Spalte mit dem Wert
 * @param size         nur Blasendiagramme: Spalte mit der Blasengröße (für alle Reihen)
 * @param categoryGroup äußere Kategorienebene (z. B. Jahr über Monaten); die Vorlage braucht mehrstufige
 *                     Kategorien
 */
public record ChartMapping(String category, List<String> series, String seriesColumn, String valueColumn,
                           String size, String categoryGroup) {

    public ChartMapping {
        series = series == null ? List.of() : List.copyOf(series);
    }

    /** Ohne Blasengröße und Kategoriengruppe. */
    public ChartMapping(String category, List<String> series, String seriesColumn, String valueColumn) {
        this(category, series, seriesColumn, valueColumn, null, null);
    }

    /** Breite Form. */
    public ChartMapping(String category, List<String> series) {
        this(category, series, null, null);
    }

    /** true bei langer Form ({@code seriesColumn} und {@code valueColumn}). */
    @com.fasterxml.jackson.annotation.JsonIgnore
    public boolean isLong() {
        return seriesColumn != null && !seriesColumn.isBlank() || valueColumn != null && !valueColumn.isBlank();
    }
}
