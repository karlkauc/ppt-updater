package com.pptupdater.core.config;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Wie die Werteachse eines Charts skaliert wird. */
public enum AxisScale {

    /** Skalierung der Vorlage bleibt unverändert. */
    @JsonProperty("template")
    TEMPLATE,

    /** Feste Werte aus {@code min}, {@code max} und {@code majorUnit}. */
    @JsonProperty("fixed")
    FIXED,

    /** Feste Grenzen der Vorlage entfernen; PowerPoint skaliert selbst. */
    @JsonProperty("auto")
    AUTO,

    /** Aus den Werten berechnen: kleinster und größter Wert mit Rand, auf runde Werte gerundet. */
    @JsonProperty("data")
    DATA
}
