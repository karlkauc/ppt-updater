package com.pptupdater.ui;

import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.javafx.FontIcon;

/**
 * Gruppe im Menüband: Befehle nebeneinander, Beschriftung darunter (wie „Zwischenablage“ in Office).
 * Befehle sind große Knöpfe (Symbol über Text) oder Stapel aus bis zu drei kleinen Knöpfen.
 */
final class RibbonGroup extends VBox {

    private final String title;

    RibbonGroup(String title, Node... commands) {
        this.title = title;
        getStyleClass().add("ribbon-group");
        HBox row = new HBox(2, commands);
        row.getStyleClass().add("ribbon-commands");
        row.setAlignment(Pos.TOP_LEFT);
        VBox.setVgrow(row, Priority.ALWAYS);
        Label label = new Label(title);
        label.getStyleClass().add("ribbon-group-title");
        label.setMaxWidth(Double.MAX_VALUE);
        label.setAlignment(Pos.CENTER);
        getChildren().addAll(row, label);
    }

    String title() {
        return title;
    }

    /** Großer Befehl: Symbol (26 px) über dem Text. Vorhandene Knöpfe behalten ID, Aktion und Bindungen. */
    static <B extends ButtonBase> B large(B button, String text, Ikon icon) {
        style(button, twoLines(text), icon, "ribbon-large");
        button.setContentDisplay(ContentDisplay.TOP);
        button.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        return button;
    }

    /** Wie in Office: mehrteilige Beschriftung an der Leerstelle nahe der Mitte auf zwei Zeilen verteilen. */
    static String twoLines(String text) {
        int best = -1;
        for (int i = text.indexOf(' '); i >= 0; i = text.indexOf(' ', i + 1)) {
            if (best < 0 || Math.abs(i - text.length() / 2.0) < Math.abs(best - text.length() / 2.0)) {
                best = i;
            }
        }
        return best < 0 ? text : text.substring(0, best) + "\n" + text.substring(best + 1);
    }

    /** Kleiner Befehl: Symbol (16 px) links vom Text. */
    static <B extends ButtonBase> B small(B button, String text, Ikon icon) {
        style(button, text, icon, "ribbon-small");
        button.setContentDisplay(ContentDisplay.LEFT);
        button.setMaxWidth(Double.MAX_VALUE);
        return button;
    }

    /** Neuer großer Knopf, der eine Aktion ausführt. */
    static Button large(String id, String text, Ikon icon, Runnable action) {
        Button button = large(new Button(), text, icon);
        button.setId(id);
        button.setOnAction(e -> action.run());
        return button;
    }

    /** Neuer kleiner Knopf, der eine Aktion ausführt. */
    static Button small(String id, String text, Ikon icon, Runnable action) {
        Button button = small(new Button(), text, icon);
        button.setId(id);
        button.setOnAction(e -> action.run());
        return button;
    }

    /** Stapel aus kleinen Befehlen untereinander. */
    static VBox stack(Node... commands) {
        VBox box = new VBox(1, commands);
        box.getStyleClass().add("ribbon-stack");
        return box;
    }

    private static void style(ButtonBase button, String text, Ikon icon, String styleClass) {
        boolean primary = button.getStyleClass().contains(atlantafx.base.theme.Styles.ACCENT);
        button.getStyleClass().removeAll(atlantafx.base.theme.Styles.ACCENT, atlantafx.base.theme.Styles.DANGER,
                atlantafx.base.theme.Styles.BUTTON_OUTLINED, atlantafx.base.theme.Styles.LARGE,
                atlantafx.base.theme.Styles.SMALL, atlantafx.base.theme.Styles.FLAT);
        button.getStyleClass().addAll("ribbon-command", styleClass);
        if (primary) {
            button.getStyleClass().add("primary");
        }
        button.setText(text);
        FontIcon graphic = Icons.of(icon);
        graphic.getStyleClass().add("ribbon-icon");
        button.setGraphic(graphic);
        button.setFocusTraversable(false);
        button.setMnemonicParsing(false);
    }

    /**
     * Ausführlicher Tooltip wie in Office: Titel fett (mit Tastenkürzel), darunter eine kurze Erklärung.
     *
     * @param shortcut z. B. „Strg+S“ oder {@code null}
     */
    static <B extends ButtonBase> B tip(B button, String title, String shortcut, String description) {
        Label head = new Label(shortcut == null ? title : title + " (" + shortcut + ")");
        head.getStyleClass().add("super-tip-title");
        VBox box = new VBox(4, head);
        if (description != null) {
            Label body = new Label(description);
            body.setWrapText(true);
            body.setMaxWidth(280);
            body.getStyleClass().add("super-tip-text");
            box.getChildren().add(body);
        }
        Tooltip tooltip = new Tooltip();
        tooltip.setGraphic(box);
        tooltip.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
        tooltip.getStyleClass().add("super-tip");
        tooltip.setShowDelay(javafx.util.Duration.millis(500));
        button.setTooltip(tooltip);
        return button;
    }
}
