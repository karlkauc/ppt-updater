package com.pptupdater.core.config;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Kind of shape that is filled. */
public enum BindingType {

    @JsonProperty("text")
    TEXT,

    @JsonProperty("table")
    TABLE,

    @JsonProperty("chart")
    CHART,

    /** Controls the slide of the shape: it is removed when the query returns nothing (or 0, false). */
    @JsonProperty("slide")
    SLIDE,

    /** Replaces a picture with binary data or an image file from the query. */
    @JsonProperty("image")
    IMAGE,

    /** Colors, hides, links or resizes a shape according to rules and values from the query. */
    @JsonProperty("shape")
    SHAPE
}
