package com.pptupdater.core.config;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Where a text binding replaces placeholders. */
public enum TextTarget {

    /** In the shape itself (text box, table cells, chart title); default. */
    @JsonProperty("shape")
    SHAPE,

    /** In the speaker notes of the slide(s) the shape is on. */
    @JsonProperty("notes")
    NOTES
}
