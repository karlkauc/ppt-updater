package com.pptupdater.core.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class StyleRuleTest {

    @Test
    void parsesRuleWithSeveralFormats() {
        StyleRule rule = StyleRule.parse("risk_class = 'Very high': fill=#ffc7ce, color=9C0006, bold");
        assertThat(rule).isEqualTo(new StyleRule("risk_class", "=", "Very high", "9C0006", "FFC7CE", true));
    }

    @Test
    void comparesNumbersAsNumbersAndTextIgnoringCase() {
        assertThat(StyleRule.parse("v < 0: bold").matches(new BigDecimal("-0.01"))).isTrue();
        assertThat(StyleRule.parse("v < 0: bold").matches(BigDecimal.ZERO)).isFalse();
        assertThat(StyleRule.parse("v >= 0,05: bold").matches(0.05)).isTrue();
        assertThat(StyleRule.parse("v <> 10: bold").matches(10L)).isFalse();
        assertThat(StyleRule.parse("k = high: bold").matches("High")).isTrue();
        assertThat(StyleRule.parse("k != hoch: bold").matches(null)).isFalse();
    }

    @Test
    void rejectsUnreadableRules() {
        assertThatThrownBy(() -> StyleRule.parse("v < 0")).hasMessageContaining("nicht lesbar");
        assertThatThrownBy(() -> StyleRule.parse("v < 0: color=12")).hasMessageContaining("kein Wert wie C00000");
        assertThatThrownBy(() -> StyleRule.parse("v < 0: kursiv")).hasMessageContaining("unbekanntes Format");
    }
}
