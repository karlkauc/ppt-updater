package com.pptupdater.core.binding;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.config.AxisConfig;
import com.pptupdater.core.config.AxisPadding;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;

/**
 * Berechnet die Skalierung einer Werteachse aus den Daten ({@code "scale": "data"}).
 *
 * <ol>
 *   <li>Kleinster und größter Wert, dazu der Rand: Anteil der Spannweite oder des Werts.</li>
 *   <li>Der Rand überschreitet die 0 nicht: Bei lauter positiven Werten beginnt die Achse höchstens bei 0.</li>
 *   <li>{@code includeZero} nimmt die 0 auf, feste {@code min}/{@code max} ersetzen die berechneten Grenzen.</li>
 *   <li>Die übrigen Grenzen werden auf Vielfache des Intervalls gerundet (1, 2 oder 5 · 10ⁿ für etwa fünf
 *       Abschnitte, oder {@code majorUnit}).</li>
 * </ol>
 */
public final class AxisScaling {

    /** Angestrebte Zahl der Abschnitte zwischen den Hauptstrichen. */
    private static final int TARGET_STEPS = 5;

    private static final BigDecimal[] NICE = {BigDecimal.ONE, BigDecimal.valueOf(2), BigDecimal.valueOf(5)};

    private AxisScaling() {
    }

    /**
     * Berechnete Achse.
     *
     * @param min       kleinster Wert
     * @param max       größter Wert
     * @param majorUnit Abstand der Hauptstriche
     */
    public record Range(double min, double max, double majorUnit) {
    }

    /**
     * Berechnet die Achse.
     *
     * @param values Werte auf der Achse (bei gestapelten Charts die Summen je Kategorie); {@code null} wird ignoriert
     * @param axis   Einstellungen
     * @return die Achse, oder {@code null}, wenn es keine Werte gibt
     * @throws BindingException wenn feste Grenzen nicht zu den Daten passen (Minimum nicht kleiner als Maximum)
     */
    public static Range compute(Collection<Double> values, AxisConfig axis) throws BindingException {
        double dataMin = Double.POSITIVE_INFINITY;
        double dataMax = Double.NEGATIVE_INFINITY;
        for (Double v : values) {
            if (v != null && Double.isFinite(v)) {
                dataMin = Math.min(dataMin, v);
                dataMax = Math.max(dataMax, v);
            }
        }
        if (dataMin > dataMax) {
            return null;
        }

        double padding = Math.max(0, axis.effectivePadding());
        double lo;
        double hi;
        if (axis.effectivePaddingOf() == AxisPadding.VALUE) {
            lo = dataMin - Math.abs(dataMin) * padding;
            hi = dataMax + Math.abs(dataMax) * padding;
        } else {
            double span = dataMax - dataMin;
            lo = dataMin - span * padding;
            hi = dataMax + span * padding;
        }
        if (hi <= lo) {
            // Alle Werte gleich: etwas Platz um den Wert lassen
            double d = lo == 0 ? 1 : Math.abs(lo) * Math.max(padding, AxisConfig.DEFAULT_PADDING);
            lo -= d;
            hi += d;
        }
        // Der Rand soll die Achse nicht über die 0 hinaus verschieben
        if (dataMin >= 0 && lo < 0) {
            lo = 0;
        }
        if (dataMax <= 0 && hi > 0) {
            hi = 0;
        }
        if (axis.includeZero()) {
            lo = Math.min(lo, 0);
            hi = Math.max(hi, 0);
        }
        boolean fixedMin = axis.min() != null;
        boolean fixedMax = axis.max() != null;
        if (fixedMin) {
            lo = axis.min();
        }
        if (fixedMax) {
            hi = axis.max();
        }
        if (lo >= hi) {
            throw new BindingException(tr("'axis': Minimum %s ist nicht kleiner als Maximum %s (Werte von %s bis %s)",
                    plain(lo), plain(hi), plain(dataMin), plain(dataMax)));
        }

        BigDecimal step = axis.majorUnit() != null ? BigDecimal.valueOf(axis.majorUnit()) : niceStep(hi - lo);
        double min = fixedMin ? lo : multiple(lo, step, RoundingMode.FLOOR);
        double max = fixedMax ? hi : multiple(hi, step, RoundingMode.CEILING);
        return new Range(min, max, step.doubleValue());
    }

    /**
     * Intervall 1, 2 oder 5 · 10ⁿ, sodass die Spannweite möglichst nah an {@value #TARGET_STEPS} Abschnitte hat
     * (bei Gleichstand das größere Intervall).
     */
    static BigDecimal niceStep(double span) {
        int exponent = (int) Math.floor(Math.log10(span / TARGET_STEPS));
        BigDecimal best = null;
        double bestDistance = Double.MAX_VALUE;
        for (int e = exponent - 1; e <= exponent + 1; e++) {
            for (BigDecimal nice : NICE) {
                BigDecimal step = nice.scaleByPowerOfTen(e);
                double distance = Math.abs(span / step.doubleValue() - TARGET_STEPS);
                if (distance <= bestDistance) {
                    best = step;
                    bestDistance = distance;
                }
            }
        }
        return best.stripTrailingZeros();
    }

    /** Rundet auf ein Vielfaches von {@code step}; exakt, ohne Rundungsfehler wie 0.30000000000000004. */
    private static double multiple(double value, BigDecimal step, RoundingMode mode) {
        BigDecimal count = BigDecimal.valueOf(value).divide(step, 0, mode);
        return count.multiply(step).doubleValue();
    }

    private static String plain(double value) {
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }
}
