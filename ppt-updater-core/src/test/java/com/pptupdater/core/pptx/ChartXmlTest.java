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
        // bis zehn nur 1 oder 2 Abschnitte: kleinste Teilung bis zwanzig
        assertThat(ChartXml.dateSteps(289)).isEqualTo(17);
        assertThat(ChartXml.dateSteps(26)).isEqualTo(13);
        assertThat(ChartXml.dateSteps(22)).isEqualTo(11);
        // keine passende Teilung: nur erstes und letztes Datum
        assertThat(ChartXml.dateSteps(23)).isEqualTo(1);
        assertThat(ChartXml.dateSteps(1)).isEqualTo(1);
    }
}
