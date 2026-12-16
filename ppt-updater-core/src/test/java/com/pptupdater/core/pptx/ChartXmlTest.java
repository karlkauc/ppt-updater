package com.pptupdater.core.pptx;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ChartXmlTest {

    @Test
    void dateStepsDivideTheSpanNearSix() {
        assertThat(ChartXml.dateSteps(364)).isEqualTo(7);
        assertThat(ChartXml.dateSteps(365)).isEqualTo(5);
        assertThat(ChartXml.dateSteps(360)).isEqualTo(6);
        assertThat(ChartXml.dateSteps(2125)).isEqualTo(5);
        // up to ten only 1 or 2 steps: smallest division up to twenty
        assertThat(ChartXml.dateSteps(289)).isEqualTo(17);
        assertThat(ChartXml.dateSteps(26)).isEqualTo(13);
        assertThat(ChartXml.dateSteps(22)).isEqualTo(11);
        // no matching division: only first and last date
        assertThat(ChartXml.dateSteps(23)).isEqualTo(1);
        assertThat(ChartXml.dateSteps(1)).isEqualTo(1);
    }
}
