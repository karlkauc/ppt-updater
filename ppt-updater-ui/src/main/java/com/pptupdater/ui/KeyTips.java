package com.pptupdater.ui;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javafx.geometry.Bounds;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.Label;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Pane;

/**
 * KeyTips as in Office: Alt (or F10) shows letters over "File", the tabs and the Quick Access Toolbar.
 * A letter opens the tab and shows letters for its commands; another one runs the command.
 * Esc goes back one level, a mouse click hides everything. Alt+letter jumps directly to the tab.
 */
final class KeyTips {

    /** Fixed letters of the first level (as in the German Office version: D = Datei). */
    static final Map<String, String> TAB_KEYS = Map.ofEntries(
            Map.entry("fileButton", "D"),
            Map.entry("nav-run", "S"),
            Map.entry("nav-presentations", "P"),
            Map.entry("nav-datasources", "Q"),
            Map.entry("nav-colors", "F"),
            Map.entry("nav-library", "L"),
            Map.entry(MainView.VIEW_TAB, "A"),
            Map.entry(MainView.HELP_TAB, "H"),
            Map.entry("ribbon-bindingtools", "B"),
            Map.entry("qat-save", "1"),
            Map.entry("qat-run", "2"),
            Map.entry("qat-refresh", "3"));

    enum Level { OFF, TABS, COMMANDS }

    private final Ribbon ribbon;
    private final Pane layer = new Pane();
    private final Map<String, ButtonBase> targets = new LinkedHashMap<>();
    private final javafx.event.EventHandler<KeyEvent> pressed = this::keyPressed;
    private final javafx.event.EventHandler<KeyEvent> released = this::keyReleased;
    private final javafx.event.EventHandler<MouseEvent> mouse = e -> hide();
    private final javafx.beans.value.ChangeListener<Boolean> focus = (o, was, focused) -> {
        if (!focused) {
            hide();
        }
    };
    // weak, so that the (reused) window does not hold on to old ribbons
    private final javafx.beans.value.WeakChangeListener<Boolean> weakFocus =
            new javafx.beans.value.WeakChangeListener<>(focus);
    private Level level = Level.OFF;
    private boolean altAlone;
    private java.util.function.BooleanSupplier active = () -> true;

    KeyTips(Ribbon ribbon) {
        this.ribbon = ribbon;
        layer.setMouseTransparent(true);
        layer.setPickOnBounds(false);
        layer.getStyleClass().add("keytip-layer");
    }

    /** Layer with the badges; lies over the whole window. */
    Pane layer() {
        return layer;
    }

    Level level() {
        return level;
    }

    /** Letters of the currently visible badges (for tests). */
    Map<String, ButtonBase> targets() {
        return Map.copyOf(targets);
    }

    /** Only active while {@code active} holds (e.g. not when the File view lies over it). */
    void setActive(java.util.function.BooleanSupplier active) {
        this.active = active;
    }

    void install(Scene scene) {
        scene.addEventFilter(KeyEvent.KEY_PRESSED, pressed);
        scene.addEventFilter(KeyEvent.KEY_RELEASED, released);
        scene.addEventFilter(MouseEvent.MOUSE_PRESSED, mouse);
        if (scene.getWindow() != null) {
            scene.getWindow().focusedProperty().addListener(weakFocus);
        }
    }

    void uninstall(Scene scene) {
        hide();
        scene.removeEventFilter(KeyEvent.KEY_PRESSED, pressed);
        scene.removeEventFilter(KeyEvent.KEY_RELEASED, released);
        scene.removeEventFilter(MouseEvent.MOUSE_PRESSED, mouse);
        if (scene.getWindow() != null) {
            scene.getWindow().focusedProperty().removeListener(weakFocus);
        }
    }

    private void keyPressed(KeyEvent e) {
        if (e.getCode() == KeyCode.ALT || e.getCode() == KeyCode.ALT_GRAPH) {
            altAlone = level == Level.OFF && e.getCode() == KeyCode.ALT;
            return;
        }
        altAlone = false;
        if (e.getCode() == KeyCode.F10 && !e.isShiftDown() && !e.isShortcutDown()) {
            toggle();
            e.consume();
            return;
        }
        if (level == Level.OFF) {
            // Alt+letter: directly to the tab (e.g. Alt+D = File)
            if (e.isAltDown() && !e.isControlDown() && !e.isShortcutDown()) {
                String key = key(e);
                if (key != null && showTabs() && targets.containsKey(key)) {
                    e.consume();
                    choose(key);
                } else {
                    hide();
                }
            }
            return;
        }
        e.consume();
        if (e.getCode() == KeyCode.ESCAPE) {
            if (level == Level.COMMANDS) {
                showTabs();
            } else {
                hide();
            }
            return;
        }
        String key = key(e);
        if (key != null && targets.containsKey(key)) {
            choose(key);
        }
    }

    private void keyReleased(KeyEvent e) {
        if (e.getCode() == KeyCode.ALT && altAlone) {
            altAlone = false;
            e.consume();
            toggle();
        }
    }

    private static String key(KeyEvent e) {
        if (e.getCode().isLetterKey() || e.getCode().isDigitKey()) {
            return e.getCode().getChar().toUpperCase(Locale.ROOT);
        }
        String text = e.getText();
        return text == null || text.isBlank() ? null : text.toUpperCase(Locale.GERMAN);
    }

    void toggle() {
        if (level == Level.OFF) {
            showTabs();
        } else {
            hide();
        }
    }

    void hide() {
        level = Level.OFF;
        targets.clear();
        layer.getChildren().clear();
    }

    /** First level: File, tabs, Quick Access Toolbar. */
    boolean showTabs() {
        if (ribbon.getScene() == null || !active.getAsBoolean()) {
            return false;
        }
        hide();
        level = Level.TABS;
        List<ButtonBase> candidates = new java.util.ArrayList<>();
        candidates.add(ribbon.fileButton());
        candidates.addAll(ribbon.tabButtons());
        ribbon.quickAccess().getChildren().stream().filter(ButtonBase.class::isInstance)
                .map(ButtonBase.class::cast).forEach(candidates::add);
        for (ButtonBase b : candidates) {
            String key = TAB_KEYS.get(b.getId());
            if (key != null && b.isVisible()) {
                place(key, b, true);
            }
        }
        return true;
    }

    /** Second level: commands of the chosen tab; letters from the label. */
    void showCommands() {
        hide();
        level = Level.COMMANDS;
        java.util.Set<String> used = new java.util.HashSet<>();
        for (RibbonGroup group : ribbon.visibleGroups()) {
            for (Node node : group.lookupAll(".ribbon-command")) {
                if (node instanceof ButtonBase b && b.isVisible() && b.getScene() != null) {
                    String key = assign(b.getText(), used);
                    if (key != null) {
                        used.add(key);
                        place(key, b, false);
                    }
                }
            }
        }
    }

    /** First free letter of the label (A–Z), otherwise a digit. */
    static String assign(String text, java.util.Set<String> used) {
        String letters = text == null ? "" : text.toUpperCase(Locale.ROOT).replaceAll("[^A-Z]", "");
        for (char c : letters.toCharArray()) {
            String key = String.valueOf(c);
            if (!used.contains(key)) {
                return key;
            }
        }
        for (int i = 1; i <= 9; i++) {
            if (!used.contains(String.valueOf(i))) {
                return String.valueOf(i);
            }
        }
        return null;
    }

    private void place(String key, ButtonBase target, boolean below) {
        targets.put(key, target);
        Label tip = new Label(key);
        tip.getStyleClass().add("keytip");
        tip.setId("keytip-" + key);
        layer.getChildren().add(tip);
        Bounds bounds = target.localToScene(target.getBoundsInLocal());
        tip.applyCss();
        tip.autosize();
        // as in Office: for small commands at the bottom left of the icon, otherwise centered below the element
        boolean small = target.getStyleClass().contains("ribbon-small");
        Point2D origin = small
                ? layer.sceneToLocal(bounds.getMinX() + 2, bounds.getMaxY() - tip.getHeight() / 2 - 1)
                : layer.sceneToLocal(bounds.getMinX() + bounds.getWidth() / 2 - tip.getWidth() / 2,
                        below ? bounds.getMaxY() - 6 : bounds.getMaxY() - 10);
        tip.relocate(origin.getX(), origin.getY());
    }

    private void choose(String key) {
        ButtonBase target = targets.get(key);
        if (target == null) {
            return;
        }
        boolean tab = level == Level.TABS && ribbon.tabButtons().contains(target);
        hide();
        if (target.isDisabled()) {
            return;
        }
        target.fire();
        if (tab) {
            // tab chosen: commands get letters (visible with a collapsed ribbon too)
            javafx.scene.Parent root = ribbon.getScene().getRoot();
            root.applyCss();
            root.layout();
            showCommands();
        }
    }
}
