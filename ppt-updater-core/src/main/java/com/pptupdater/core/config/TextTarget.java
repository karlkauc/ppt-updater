package com.pptupdater.core.config;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Wo ein Text-Binding Platzhalter ersetzt. */
public enum TextTarget {

    /** Im Shape selbst (Textfeld, Tabellenzellen, Chart-Titel); Standard. */
    @JsonProperty("shape")
    SHAPE,

    /** In den Sprechernotizen der Folie(n), auf denen das Shape liegt. */
    @JsonProperty("notes")
    NOTES
}
