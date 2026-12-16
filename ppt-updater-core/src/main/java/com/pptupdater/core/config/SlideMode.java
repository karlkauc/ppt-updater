package com.pptupdater.core.config;

import com.fasterxml.jackson.annotation.JsonProperty;

/** What a slide binding does with the slide of its shape. */
public enum SlideMode {

    /** Remove the slide when the query returns nothing (or 0, false) (default). */
    @JsonProperty("remove")
    REMOVE,

    /** Hide the slide instead of removing it (stays in the file, is skipped in the slide show). */
    @JsonProperty("hide")
    HIDE,

    /** Copy the slide per result row; the columns of the row are parameters on the copy. */
    @JsonProperty("repeat")
    REPEAT,

    /** Move the slide to the position named by the first value (1 = first slide). */
    @JsonProperty("move")
    MOVE
}
