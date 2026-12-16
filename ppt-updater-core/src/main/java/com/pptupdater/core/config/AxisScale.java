package com.pptupdater.core.config;

import com.fasterxml.jackson.annotation.JsonProperty;

/** How the value axis of a chart is scaled. */
public enum AxisScale {

    /** The scaling of the template stays unchanged. */
    @JsonProperty("template")
    TEMPLATE,

    /** Fixed values from {@code min}, {@code max} and {@code majorUnit}. */
    @JsonProperty("fixed")
    FIXED,

    /** Remove the fixed bounds of the template; PowerPoint scales by itself. */
    @JsonProperty("auto")
    AUTO,

    /** Calculated from the values: smallest and largest value with margin, rounded to round values. */
    @JsonProperty("data")
    DATA
}
