package com.pptupdater.core.config;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Scaling and format of the value axis of a chart. Empty values leave the template unchanged.
 *
 * @param scale       kind of scaling; if missing, {@code fixed} applies when {@code min}, {@code max} or
 *                    {@code majorUnit} are set, otherwise {@code template}
 * @param min         smallest value of the axis; with {@code data} it replaces the calculated value
 * @param max         largest value of the axis; with {@code data} it replaces the calculated value
 * @param majorUnit   distance of the major tick marks; with {@code data} values are rounded to multiples of it
 * @param format      number format of the labels in Excel format, e.g. {@code 0 %} or {@code #,##0}
 * @param padding     {@code data} only: margin as a fraction, e.g. {@code 0.1} for 10 % (default 0.1)
 * @param paddingOf   {@code data} only: margin relative to the range ({@code range}, default) or to the value
 * @param includeZero {@code data} only: 0 is always on the axis (e.g. for columns)
 */
public record AxisConfig(
        AxisScale scale,
        Double min,
        Double max,
        Double majorUnit,
        String format,
        Double padding,
        AxisPadding paddingOf,
        @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean includeZero) {

    /** Default margin with {@code data}: 10 %. */
    public static final double DEFAULT_PADDING = 0.1;

    /** Fixed values or format only (without a kind of scaling). */
    public AxisConfig(Double min, Double max, Double majorUnit, String format) {
        this(null, min, max, majorUnit, format, null, null, false);
    }

    /** The effective kind of scaling. */
    @JsonIgnore
    public AxisScale effectiveScale() {
        if (scale != null) {
            return scale;
        }
        return min != null || max != null || majorUnit != null ? AxisScale.FIXED : AxisScale.TEMPLATE;
    }

    /** The effective margin with {@code data}. */
    @JsonIgnore
    public double effectivePadding() {
        return padding != null ? padding : DEFAULT_PADDING;
    }

    /** The effective reference of the margin with {@code data}. */
    @JsonIgnore
    public AxisPadding effectivePaddingOf() {
        return paddingOf != null ? paddingOf : AxisPadding.RANGE;
    }
}
