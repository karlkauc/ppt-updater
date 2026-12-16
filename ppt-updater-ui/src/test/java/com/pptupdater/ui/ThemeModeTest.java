package com.pptupdater.ui;

import static org.assertj.core.api.Assertions.assertThat;

import javafx.application.ColorScheme;
import org.junit.jupiter.api.Test;

/** Pure logic, without JavaFX user interface. */
class ThemeModeTest {

    @Test
    void effectiveTheme() {
        assertThat(ThemeManager.isDark(ThemeManager.Mode.SYSTEM, ColorScheme.DARK)).isTrue();
        assertThat(ThemeManager.isDark(ThemeManager.Mode.SYSTEM, ColorScheme.LIGHT)).isFalse();
        assertThat(ThemeManager.isDark(ThemeManager.Mode.DARK, ColorScheme.LIGHT)).isTrue();
        assertThat(ThemeManager.isDark(ThemeManager.Mode.LIGHT, ColorScheme.DARK)).isFalse();
    }
}
