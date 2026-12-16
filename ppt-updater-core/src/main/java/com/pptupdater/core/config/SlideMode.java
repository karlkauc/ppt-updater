package com.pptupdater.core.config;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Was ein Folien-Binding mit der Folie seines Shapes macht. */
public enum SlideMode {

    /** Folie entfernen, wenn die Abfrage nichts (oder 0, falsch) liefert (Standard). */
    @JsonProperty("remove")
    REMOVE,

    /** Folie ausblenden statt entfernen (bleibt in der Datei, wird in der Bildschirmpräsentation übersprungen). */
    @JsonProperty("hide")
    HIDE,

    /** Folie je Ergebniszeile kopieren; die Spalten der Zeile gelten auf der Kopie als Parameter. */
    @JsonProperty("repeat")
    REPEAT,

    /** Folie an die Position verschieben, die der erste Wert nennt (1 = erste Folie). */
    @JsonProperty("move")
    MOVE
}
