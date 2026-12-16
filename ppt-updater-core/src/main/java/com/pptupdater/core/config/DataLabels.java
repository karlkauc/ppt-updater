package com.pptupdater.core.config;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Data labels of a chart. */
public enum DataLabels {

    /** Value at every data point. */
    @JsonProperty("value")
    VALUE,

    /** Share in percent (pie, doughnut). */
    @JsonProperty("percent")
    PERCENT,

    /** Category and value. */
    @JsonProperty("category")
    CATEGORY,

    /** No labels. */
    @JsonProperty("none")
    NONE
}
