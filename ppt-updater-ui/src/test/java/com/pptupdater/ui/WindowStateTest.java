package com.pptupdater.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import javafx.geometry.Rectangle2D;
import org.junit.jupiter.api.Test;

class WindowStateTest {

    private static final Rectangle2D LAPTOP = new Rectangle2D(0, 0, 1920, 1040);
    private static final Rectangle2D RIGHT = new Rectangle2D(1920, 0, 2560, 1400);

    @Test
    void firstStartIsCenteredWithDefaultSize() {
        assertThat(WindowState.fit(null, List.of(LAPTOP)))
                .isEqualTo(new WindowState(370, 140, 1180, 760, false));
    }

    @Test
    void keepsWindowOnSecondScreen() {
        var saved = new WindowState(2200, 100, 1400, 900, false);
        assertThat(WindowState.fit(saved, List.of(LAPTOP, RIGHT))).isEqualTo(saved);
    }

    @Test
    void movesWindowBackWhenSecondScreenIsGone() {
        var saved = new WindowState(2200, 100, 1400, 900, true);
        assertThat(WindowState.fit(saved, List.of(LAPTOP)))
                .isEqualTo(new WindowState(260, 70, 1400, 900, true));
    }

    @Test
    void shrinksAndClampsToScreen() {
        var saved = new WindowState(1500, -50, 2400, 1200, false);
        assertThat(WindowState.fit(saved, List.of(LAPTOP)))
                .isEqualTo(new WindowState(0, 0, 1920, 1040, false));
    }
}
