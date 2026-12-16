package com.pptupdater.core.config;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Skalierung und Format der Werteachse eines Charts. Leere Angaben lassen die Vorlage unverändert.
 *
 * @param scale       Art der Skalierung; fehlt sie, gilt {@code fixed}, wenn {@code min}, {@code max} oder
 *                    {@code majorUnit} gesetzt sind, sonst {@code template}
 * @param min         kleinster Wert der Achse; bei {@code data} ersetzt er den berechneten Wert
 * @param max         größter Wert der Achse; bei {@code data} ersetzt er den berechneten Wert
 * @param majorUnit   Abstand der Hauptstriche; bei {@code data} wird auf Vielfache davon gerundet
 * @param format      Zahlenformat der Beschriftung im Excel-Format, z. B. {@code 0 %} oder {@code #,##0}
 * @param padding     nur {@code data}: Rand als Anteil, z. B. {@code 0.1} für 10 % (Standard 0.1)
 * @param paddingOf   nur {@code data}: Rand bezogen auf die Spannweite ({@code range}, Standard) oder den Wert
 * @param includeZero nur {@code data}: 0 liegt immer auf der Achse (z. B. für Säulen)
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

    /** Standard-Rand bei {@code data}: 10 %. */
    public static final double DEFAULT_PADDING = 0.1;

    /** Feste Werte bzw. nur Format (ohne Angabe der Skalierung). */
    public AxisConfig(Double min, Double max, Double majorUnit, String format) {
        this(null, min, max, majorUnit, format, null, null, false);
    }

    /** Die wirksame Art der Skalierung. */
    @JsonIgnore
    public AxisScale effectiveScale() {
        if (scale != null) {
            return scale;
        }
        return min != null || max != null || majorUnit != null ? AxisScale.FIXED : AxisScale.TEMPLATE;
    }

    /** Der wirksame Rand bei {@code data}. */
    @JsonIgnore
    public double effectivePadding() {
        return padding != null ? padding : DEFAULT_PADDING;
    }

    /** Der wirksame Bezug des Rands bei {@code data}. */
    @JsonIgnore
    public AxisPadding effectivePaddingOf() {
        return paddingOf != null ? paddingOf : AxisPadding.RANGE;
    }
}
