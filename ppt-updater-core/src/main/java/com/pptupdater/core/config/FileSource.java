package com.pptupdater.core.config;

/**
 * Datei einer Datenquelle vom Typ {@code excel} oder {@code csv}.
 *
 * @param path         Pfad zur Datei, absolut oder relativ zur {@code datasources.json}
 * @param delimiter    nur CSV: Trennzeichen ({@code ;}, {@code ,}, {@code \t} oder {@code |}); ohne Angabe wird es aus der
 *                     ersten Zeile erkannt
 * @param charset      nur CSV: Zeichensatz, z. B. {@code UTF-8} oder {@code windows-1252}; ohne Angabe UTF-8 und,
 *                     falls die Datei kein gültiges UTF-8 ist, windows-1252
 * @param decimalComma nur CSV: {@code true} = Dezimalkomma ({@code 1.234,5}), {@code false} = Dezimalpunkt
 *                     ({@code 1,234.5}); ohne Angabe Dezimalkomma bei Trennzeichen {@code ;}, sonst Dezimalpunkt
 * @param table        nur CSV: Name der Tabelle in Abfragen; ohne Angabe der Dateiname ohne Endung
 */
public record FileSource(String path, String delimiter, String charset, Boolean decimalComma, String table) {

    /** Nur der Pfad (z. B. Excel). */
    public static FileSource of(String path) {
        return new FileSource(path, null, null, null, null);
    }

    /** Kopie mit anderem Pfad. */
    public FileSource withPath(String newPath) {
        return new FileSource(newPath, delimiter, charset, decimalComma, table);
    }
}
