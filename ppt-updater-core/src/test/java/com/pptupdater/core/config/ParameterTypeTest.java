package com.pptupdater.core.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class ParameterTypeTest {

    @Test
    void parsesIsoAndGermanDates() {
        assertThat(ParameterType.DATE.parse("2026-10-31")).isEqualTo(LocalDate.of(2026, 10, 31));
        assertThat(ParameterType.DATE.parse(" 31.10.2026 ")).isEqualTo(LocalDate.of(2026, 10, 31));
    }

    @Test
    void rejectsInvalidDate() {
        assertThatThrownBy(() -> ParameterType.DATE.parse("31.02.2026"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("kein gültiges Datum");
    }

    @Test
    void resolvesEnglishRelativeDates() {
        LocalDate today = LocalDate.of(2026, 11, 18);
        assertThat(ParameterType.DATE.parse("today", today)).isEqualTo(today);
        assertThat(ParameterType.DATE.parse("today(-1)", today)).isEqualTo(LocalDate.of(2026, 11, 17));
        assertThat(ParameterType.DATE.parse("endOfMonth(-1)", today)).isEqualTo(LocalDate.of(2026, 10, 31));
        assertThat(ParameterType.DATE.parse(" endofmonth ( -2 ) ", today)).isEqualTo(LocalDate.of(2026, 9, 30));
        assertThat(ParameterType.DATE.parse("startOfMonth(1)", today)).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(ParameterType.DATE.parse("endOfQuarter(-1)", today)).isEqualTo(LocalDate.of(2026, 9, 30));
        assertThat(ParameterType.DATE.parse("endOfYear(-1)", today)).isEqualTo(LocalDate.of(2025, 12, 31));
        assertThat(ParameterType.isRelativeDate("endOfMonth(-1)")).isTrue();
    }

    /** The German names remain valid aliases. */
    @Test
    void resolvesRelativeDates() {
        LocalDate today = LocalDate.of(2026, 11, 18);
        assertThat(ParameterType.DATE.parse("heute", today)).isEqualTo(today);
        assertThat(ParameterType.DATE.parse("heute(-1)", today)).isEqualTo(LocalDate.of(2026, 11, 17));
        assertThat(ParameterType.DATE.parse("monatsende(-1)", today)).isEqualTo(LocalDate.of(2026, 10, 31));
        assertThat(ParameterType.DATE.parse(" Monatsende ( -2 ) ", today)).isEqualTo(LocalDate.of(2026, 9, 30));
        assertThat(ParameterType.DATE.parse("monatsende", today)).isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(ParameterType.DATE.parse("monatsanfang(1)", today)).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(ParameterType.DATE.parse("quartalsende(-1)", today)).isEqualTo(LocalDate.of(2026, 9, 30));
        assertThat(ParameterType.DATE.parse("quartalsende", today)).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(ParameterType.DATE.parse("quartalsende(-4)", LocalDate.of(2026, 2, 1)))
                .isEqualTo(LocalDate.of(2025, 3, 31));
        assertThat(ParameterType.DATE.parse("jahresende(-1)", today)).isEqualTo(LocalDate.of(2025, 12, 31));
        assertThat(ParameterType.DATE.parse("monatsende(-1)", LocalDate.of(2026, 3, 31)))
                .isEqualTo(LocalDate.of(2026, 2, 28));
        assertThat(ParameterType.isRelativeDate("monatsende(-1)")).isTrue();
        assertThat(ParameterType.isRelativeDate("31.10.2026")).isFalse();
        assertThatThrownBy(() -> ParameterType.DATE.parse("morgen", today)).hasMessageContaining("endOfMonth(-1)");
    }

    @Test
    void parsesNumbersInGermanAndPlainNotation() {
        assertThat(ParameterType.NUMBER.parse("1234.5")).isEqualTo(new java.math.BigDecimal("1234.5"));
        assertThat(ParameterType.NUMBER.parse("1234,5")).isEqualTo(new java.math.BigDecimal("1234.5"));
        assertThat(ParameterType.NUMBER.parse("1.234,5")).isEqualTo(new java.math.BigDecimal("1234.5"));
        assertThat(ParameterType.NUMBER.parse("-42")).isEqualTo(new java.math.BigDecimal("-42"));
        assertThatThrownBy(() -> ParameterType.NUMBER.parse("zwölf")).hasMessageContaining("keine gültige Zahl");
    }

    @Test
    void stringIsStripped() {
        assertThat(ParameterType.STRING.parse(" F001 ")).isEqualTo("F001");
    }

    @Test
    void rejectsMissingValue() {
        assertThatThrownBy(() -> ParameterType.STRING.parse("  ")).hasMessage("Wert fehlt");
    }
}
