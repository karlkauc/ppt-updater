package com.pptupdater.core.library;

import com.pptupdater.core.config.ParameterType;

/**
 * Result column of a library query ({@code -- @column name type Beschreibung | Description}).
 *
 * @param name        column name in the result
 * @param type        type of the values
 * @param description description in German and English
 */
public record LibraryColumn(String name, ParameterType type, LocalizedText description) {

    public LibraryColumn {
        description = description == null ? LocalizedText.EMPTY : description;
    }
}
