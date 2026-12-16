package com.pptupdater.core.binding;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.config.AxisConfig;
import com.pptupdater.core.config.AxisPadding;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;

/**
 * Computes the scaling of a value axis from the data ({@code "scale": "data"}).
 *
 * <ol>
 *   <li>Smallest and largest value plus the padding: share of the range or of the value.</li>
 *   <li>The padding does not cross 0: with only positive values the axis starts at 0 at the lowest.</li>
 *   <li>{@code includeZero} includes 0, fixed {@code min}/{@code max} replace the computed bounds.</li>
 *   <li>The other bounds are rounded to multiples of the interval (1, 2 or 5 · 10ⁿ for about five
 *       steps, or {@code majorUnit}).</li>
 * </ol>
 */
public final class AxisScaling {

    /** Desired number of steps between the major tick marks. */
    private static final int TARGET_STEPS = 5;

    private static final BigDecimal[] NICE = {BigDecimal.ONE, BigDecimal.valueOf(2), BigDecimal.valueOf(5)};

    private AxisScaling() {
    }

    /**
     * Computed axis.
     *
     * @param min       smallest value
     * @param max       largest value
     * @param majorUnit distance between the major tick marks
     */
    public record Range(double min, double max, double majorUnit) {
    }

    /**
     * Computes the axis.
     *
     * @param values values on the axis (for stacked charts the sums per category); {@code null} is ignored
     * @param axis   settings
     * @return the axis, or {@code null} if there are no values
     * @throws BindingException if fixed bounds do not fit the data (minimum not smaller than maximum)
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
            // all values equal: leave some room around the value
            double d = lo == 0 ? 1 : Math.abs(lo) * Math.max(padding, AxisConfig.DEFAULT_PADDING);
            lo -= d;
            hi += d;
        }
        // the padding must not move the axis across 0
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
     * Interval 1, 2 or 5 · 10ⁿ so that the range has as close to {@value #TARGET_STEPS} steps as possible
     * (on a tie the larger interval).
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

    /** Rounds to a multiple of {@code step}; exact, without rounding errors like 0.30000000000000004. */
    private static double multiple(double value, BigDecimal step, RoundingMode mode) {
        BigDecimal count = BigDecimal.valueOf(value).divide(step, 0, mode);
        return count.multiply(step).doubleValue();
    }

    private static String plain(double value) {
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }
}
