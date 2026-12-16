package com.pptupdater.core.library;

import com.pptupdater.core.config.ParameterType;

/**
 * Parameter of a library query ({@code -- @param name type [= default] Beschreibung | Description}).
 *
 * @param name         name as in the SQL ({@code :name})
 * @param type         type of the value
 * @param defaultValue default value in the input syntax of the type (e.g. {@code endOfMonth(-1)}); {@code null} = none
 * @param description  description in German and English
 */
public record LibraryParameter(String name, ParameterType type, String defaultValue, LocalizedText description) {

    public LibraryParameter {
        description = description == null ? LocalizedText.EMPTY : description;
        defaultValue = defaultValue == null || defaultValue.isBlank() ? null : defaultValue.strip();
    }
}
