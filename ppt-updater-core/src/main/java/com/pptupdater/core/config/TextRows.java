package com.pptupdater.core.config;

import com.fasterxml.jackson.annotation.JsonProperty;

/** How a text binding uses several result rows. */
public enum TextRows {

    /** Only the first row (default). */
    @JsonProperty("first")
    FIRST,

    /** Every paragraph with column placeholders is repeated per row (e.g. bullet list). */
    @JsonProperty("paragraphs")
    PARAGRAPHS
}
