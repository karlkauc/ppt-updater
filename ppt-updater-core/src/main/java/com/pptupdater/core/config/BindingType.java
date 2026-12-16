package com.pptupdater.core.config;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Art des Shapes, das befüllt wird. */
public enum BindingType {

    @JsonProperty("text")
    TEXT,

    @JsonProperty("table")
    TABLE,

    @JsonProperty("chart")
    CHART,

    /** Steuert die Folie des Shapes: Sie wird entfernt, wenn die Abfrage nichts (oder 0, falsch) liefert. */
    @JsonProperty("slide")
    SLIDE,

    /** Ersetzt ein Bild durch Binärdaten oder eine Bilddatei aus der Abfrage. */
    @JsonProperty("image")
    IMAGE,

    /** Färbt, versteckt, verlinkt oder skaliert eine Form nach Regeln und Werten aus der Abfrage. */
    @JsonProperty("shape")
    SHAPE
}
