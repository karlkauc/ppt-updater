package com.pptupdater.ui;

import java.util.List;
import javafx.geometry.Rectangle2D;

/**
 * Remembered window state. At startup it is adjusted to the existing screens so that a window
 * does not lie invisibly outside after a second screen was unplugged.
 */
record WindowState(double x, double y, double width, double height, boolean maximized) {

    static final double DEFAULT_WIDTH = 1180;
    static final double DEFAULT_HEIGHT = 760;
    /** This much of the window must be on a screen, otherwise it is placed again. */
    static final double MIN_VISIBLE = 120;

    /**
     * Adjusts the state to the screens (visible areas without taskbar): windows that are too large are
     * made smaller, windows outside all screens are centered on the first one.
     */
    static WindowState fit(WindowState saved, List<Rectangle2D> screens) {
        Rectangle2D primary = screens.getFirst();
        if (saved == null) {
            return centered(primary, DEFAULT_WIDTH, DEFAULT_HEIGHT, false);
        }
        Rectangle2D target = screens.stream().filter(s -> visibleArea(saved, s) >= MIN_VISIBLE * MIN_VISIBLE / 4)
                .findFirst().orElse(null);
        if (target == null) {
            return centered(primary, saved.width, saved.height, saved.maximized);
        }
        double width = Math.min(saved.width, target.getWidth());
        double height = Math.min(saved.height, target.getHeight());
        double x = clamp(saved.x, target.getMinX(), target.getMaxX() - width);
        double y = clamp(saved.y, target.getMinY(), target.getMaxY() - height);
        return new WindowState(x, y, width, height, saved.maximized);
    }

    private static WindowState centered(Rectangle2D screen, double w, double h, boolean maximized) {
        double width = Math.min(w, screen.getWidth());
        double height = Math.min(h, screen.getHeight());
        return new WindowState(screen.getMinX() + (screen.getWidth() - width) / 2,
                screen.getMinY() + (screen.getHeight() - height) / 2, width, height, maximized);
    }

    private static double visibleArea(WindowState s, Rectangle2D screen) {
        double w = Math.min(s.x + s.width, screen.getMaxX()) - Math.max(s.x, screen.getMinX());
        double h = Math.min(s.y + s.height, screen.getMaxY()) - Math.max(s.y, screen.getMinY());
        return w > 0 && h > 0 ? w * h : 0;
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(value, Math.max(min, max)));
    }
}
