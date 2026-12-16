package com.pptupdater.core.config;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Worauf sich der Rand bei der Skalierung aus den Daten bezieht. */
public enum AxisPadding {

    /** Anteil der Spannweite (größter minus kleinster Wert), Standard. */
    @JsonProperty("range")
    RANGE,

    /** Anteil des Werts selbst: kleinster Wert − |Wert| · Rand, größter Wert + |Wert| · Rand. */
    @JsonProperty("value")
    VALUE
}
