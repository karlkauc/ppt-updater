package com.pptupdater.core.config;

/**
 * Eine Tabellenspalte aus {@code columns}: {@code "spalte"} oder mit Format
 * {@code "spalte:#,##0.0 %"} (gleiche Syntax wie bei Platzhaltern).
 *
 * @param column Spaltenname im Abfrageergebnis
 * @param format optionales Format, sonst {@code null}
 */
public record ColumnSpec(String column, String format) {

    public static ColumnSpec parse(String spec) {
        int colon = spec.indexOf(':');
        if (colon < 0) {
            return new ColumnSpec(spec.strip(), null);
        }
        String format = spec.substring(colon + 1);
        return new ColumnSpec(spec.substring(0, colon).strip(), format.isBlank() ? null : format);
    }
}
