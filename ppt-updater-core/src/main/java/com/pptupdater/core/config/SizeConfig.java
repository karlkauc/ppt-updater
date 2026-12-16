package com.pptupdater.core.config;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Größe einer Form nach einem Wert, z. B. Fortschrittsbalken: Breite = Vorlagenbreite × Wert / {@code max}.
 *
 * @param column    Spalte mit dem Wert
 * @param max       Wert für die volle Größe der Vorlage (Standard 1, z. B. 100 für Prozentzahlen)
 * @param direction {@code width} (Standard) oder {@code height}
 */
public record SizeConfig(String column, Double max, Direction direction) {

    /** Richtung, in der die Form wächst. */
    public enum Direction {
        @JsonProperty("width")
        WIDTH,
        @JsonProperty("height")
        HEIGHT
    }

    public double effectiveMax() {
        return max == null || max <= 0 ? 1 : max;
    }

    public Direction effectiveDirection() {
        return direction == null ? Direction.WIDTH : direction;
    }
}
