package com.pptupdater.core.binding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pptupdater.core.config.AxisConfig;
import com.pptupdater.core.config.AxisPadding;
import com.pptupdater.core.config.AxisScale;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class AxisScalingTest {

    private static AxisConfig data(Double min, Double max, Double majorUnit, Double padding, AxisPadding of,
                                   boolean includeZero) {
        return new AxisConfig(AxisScale.DATA, min, max, majorUnit, null, padding, of, includeZero);
    }

    private static AxisScaling.Range compute(AxisConfig axis, Double... values) throws BindingException {
        return AxisScaling.compute(Arrays.asList(values), axis);
    }

    @Test
    void paddingOfRangeIsRoundedToNiceSteps() throws Exception {
        // 95–110, padding 10 % of the range → 93.5–111.5 → interval 5 → 90–115
        assertThat(compute(data(null, null, null, null, null, false), 95.0, 110.0, 100.0))
                .isEqualTo(new AxisScaling.Range(90, 115, 5));
    }

    @Test
    void paddingOfValue() throws Exception {
        // 95–110, 10 % of the value → 85.5–121 → interval 10 → 80–130
        assertThat(compute(data(null, null, null, 0.1, AxisPadding.VALUE, false), 95.0, 110.0))
                .isEqualTo(new AxisScaling.Range(80, 130, 10));
    }

    @Test
    void paddingOfValueRespectsSign() throws Exception {
        // −20 to −10, 10 % of the value → −22 to −9 → interval 2 → −22 to −8
        assertThat(compute(data(null, null, null, 0.1, AxisPadding.VALUE, false), -20.0, -10.0))
                .isEqualTo(new AxisScaling.Range(-22, -8, 2));
    }

    @Test
    void paddingDoesNotCrossZero() throws Exception {
        // 0–100: the padding would give −10, but the axis starts at 0
        assertThat(compute(data(null, null, null, null, null, false), 0.0, 100.0))
                .isEqualTo(new AxisScaling.Range(0, 120, 20));
    }

    @Test
    void includeZero() throws Exception {
        assertThat(compute(data(null, null, null, 0.0, null, true), 95.0, 110.0))
                .isEqualTo(new AxisScaling.Range(0, 120, 20));
    }

    @Test
    void fixedBoundReplacesComputedOne() throws Exception {
        assertThat(compute(data(0.0, null, null, null, null, false), 95.0, 110.0))
                .isEqualTo(new AxisScaling.Range(0, 120, 20));
        assertThat(compute(data(null, 200.0, null, null, null, false), 95.0, 110.0).max()).isEqualTo(200);
    }

    @Test
    void majorUnitIsUsedForRounding() throws Exception {
        assertThat(compute(data(null, null, 2.0, null, null, false), 95.0, 110.0))
                .isEqualTo(new AxisScaling.Range(92, 112, 2));
    }

    @Test
    void smallFractionsWithoutRoundingErrors() throws Exception {
        // 1.2 % to 4.7 % → interval 1 % without 0.30000000000000004
        var range = compute(data(null, null, null, null, null, false), 0.012, 0.047);
        assertThat(range).isEqualTo(new AxisScaling.Range(0.0, 0.06, 0.01));
    }

    @Test
    void equalValuesGetSpace() throws Exception {
        var range = compute(data(null, null, null, null, null, false), 50.0, 50.0, null);
        assertThat(range.min()).isLessThan(50);
        assertThat(range.max()).isGreaterThan(50);
    }

    @Test
    void noValues() throws Exception {
        assertThat(AxisScaling.compute(List.of(), data(null, null, null, null, null, false))).isNull();
        assertThat(compute(data(null, null, null, null, null, false), (Double) null)).isNull();
    }

    @Test
    void fixedMinAboveData() {
        assertThatThrownBy(() -> compute(data(0.0, null, null, null, null, false), -20.0, -10.0))
                .isInstanceOf(BindingException.class).hasMessageContaining("Minimum 0");
    }

    @Test
    void effectiveScaleKeepsOldConfigurations() {
        assertThat(new AxisConfig(0.0, 1.0, null, null).effectiveScale()).isEqualTo(AxisScale.FIXED);
        assertThat(new AxisConfig(null, null, null, "0 %").effectiveScale()).isEqualTo(AxisScale.TEMPLATE);
    }
}
