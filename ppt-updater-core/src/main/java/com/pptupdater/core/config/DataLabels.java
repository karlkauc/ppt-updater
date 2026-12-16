package com.pptupdater.core.config;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Datenbeschriftungen eines Charts. */
public enum DataLabels {

    /** Wert an jedem Datenpunkt. */
    @JsonProperty("value")
    VALUE,

    /** Anteil in Prozent (Torte, Ring). */
    @JsonProperty("percent")
    PERCENT,

    /** Kategorie und Wert. */
    @JsonProperty("category")
    CATEGORY,

    /** Keine Beschriftungen. */
    @JsonProperty("none")
    NONE
}
