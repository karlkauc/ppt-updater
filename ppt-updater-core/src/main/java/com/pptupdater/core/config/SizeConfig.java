package com.pptupdater.core.config;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Size of a shape according to a value, e.g. a progress bar: width = template width × value / {@code max}.
 *
 * @param column    column with the value
 * @param max       value for the full size of the template (default 1, e.g. 100 for percentages)
 * @param direction {@code width} (default) or {@code height}
 */
public record SizeConfig(String column, Double max, Direction direction) {

    /** Direction in which the shape grows. */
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
