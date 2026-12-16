package com.pptupdater.core.library;

import com.pptupdater.core.config.ParameterType;

/**
 * Parameter einer Bibliotheks-Abfrage ({@code -- @param name typ [= standard] Beschreibung | Description}).
 *
 * @param name         Name wie im SQL ({@code :name})
 * @param type         Typ des Werts
 * @param defaultValue Standardwert in der Eingabesyntax des Typs (z. B. {@code monatsende(-1)}); {@code null} = keiner
 * @param description  Beschreibung auf Deutsch und Englisch
 */
public record LibraryParameter(String name, ParameterType type, String defaultValue, LocalizedText description) {

    public LibraryParameter {
        description = description == null ? LocalizedText.EMPTY : description;
        defaultValue = defaultValue == null || defaultValue.isBlank() ? null : defaultValue.strip();
    }
}
