package com.pptupdater.core.config;

import com.fasterxml.jackson.annotation.JsonProperty;

/** What the margin refers to when scaling from the data. */
public enum AxisPadding {

    /** Fraction of the range (largest minus smallest value), default. */
    @JsonProperty("range")
    RANGE,

    /** Fraction of the value itself: smallest value − |value| · margin, largest value + |value| · margin. */
    @JsonProperty("value")
    VALUE
}
