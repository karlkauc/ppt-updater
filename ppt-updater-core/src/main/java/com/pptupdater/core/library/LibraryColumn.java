package com.pptupdater.core.library;

import com.pptupdater.core.config.ParameterType;

/**
 * Ergebnisspalte einer Bibliotheks-Abfrage ({@code -- @column name typ Beschreibung | Description}).
 *
 * @param name        Spaltenname im Ergebnis
 * @param type        Typ der Werte
 * @param description Beschreibung auf Deutsch und Englisch
 */
public record LibraryColumn(String name, ParameterType type, LocalizedText description) {

    public LibraryColumn {
        description = description == null ? LocalizedText.EMPTY : description;
    }
}
