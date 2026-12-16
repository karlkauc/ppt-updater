package com.pptupdater.core.format;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class ValueFormatterTest {

    private final ValueFormatter f = new ValueFormatter();

    @Test
    void textForEmptyValuesAfterBar() {
        assertThat(f.format(null, "0.00 %|-")).isEqualTo("-");
        assertThat(f.format("", "dd.MM.yyyy|–")).isEqualTo("–");
        assertThat(f.format(new java.math.BigDecimal("0.0278"), "0.00%|-")).isEqualTo("2,78%");
        assertThat(f.format(java.time.LocalDate.of(2031, 2, 20), "dd.MM.yyyy|-")).isEqualTo("20.02.2031");
        assertThat(f.format(null, "|k. A.")).isEqualTo("k. A.");
    }

    @Test
    void formatsNumbersInGermanStyle() {
        assertThat(f.format(new BigDecimal("1234.5"))).isEqualTo("1.234,50");
        assertThat(f.format(new BigDecimal("-1234567.005"))).isEqualTo("-1.234.567,01");
        assertThat(f.format(2.345)).isEqualTo("2,35");
        assertThat(f.format(1234L)).isEqualTo("1.234");
        assertThat(f.format(42)).isEqualTo("42");
        assertThat(f.format(new BigInteger("1000000"))).isEqualTo("1.000.000");
        // Oracle NUMBER without decimal places comes as BigDecimal with scale 0
        assertThat(f.format(new BigDecimal("1500"))).isEqualTo("1.500");
        assertThat(f.format(new BigDecimal("102.0000"))).isEqualTo("102,00");
    }

    @Test
    void formatsDates() {
        assertThat(f.format(LocalDate.of(2026, 10, 31))).isEqualTo("31.10.2026");
        assertThat(f.format(LocalDateTime.of(2026, 10, 31, 14, 5))).isEqualTo("31.10.2026 14:05");
    }

    @Test
    void formatsOtherValues() {
        assertThat(f.format(null)).isEmpty();
        assertThat(f.format("Text")).isEqualTo("Text");
        assertThat(f.format(true)).isEqualTo("Ja");
    }

    @Test
    void appliesCustomPatterns() {
        assertThat(f.format(LocalDate.of(2026, 10, 31), "MMMM yyyy")).isEqualTo("Oktober 2026");
        assertThat(f.format(new BigDecimal("0.0523"), "#,##0.0 %")).isEqualTo("5,2 %");
        assertThat(f.format(new BigDecimal("1234.5678"), "#,##0.000")).isEqualTo("1.234,568");
        assertThat(f.format("Text", "egal")).isEqualTo("Text");
    }

    @Test
    void rejectsInvalidPatterns() {
        assertThatThrownBy(() -> f.format(LocalDate.of(2026, 1, 1), "HH:mm"))
                .hasMessage("Ungültiges Datumsformat 'HH:mm'");
        assertThatThrownBy(() -> f.format(1.0, "#,##0.0.0"))
                .hasMessage("Ungültiges Zahlenformat '#,##0.0.0'");
    }

    @Test
    void formatsWithOtherLocales() {
        var en = new ValueFormatter(java.util.Locale.UK);
        assertThat(en.format(new BigDecimal("1234.5"))).isEqualTo("1,234.50");
        assertThat(en.format(LocalDate.of(2026, 10, 31))).isEqualTo("31 Oct 2026");
        assertThat(en.format(LocalDate.of(2026, 10, 31), "MMMM yyyy")).isEqualTo("October 2026");
        assertThat(en.format(true)).isEqualTo("Yes");
        var ch = new ValueFormatter(java.util.Locale.forLanguageTag("de-CH"));
        assertThat(ch.format(LocalDate.of(2026, 10, 31))).isEqualTo("31.10.2026");
        assertThat(ch.format(1234567)).isEqualTo("1’234’567");
    }
}
