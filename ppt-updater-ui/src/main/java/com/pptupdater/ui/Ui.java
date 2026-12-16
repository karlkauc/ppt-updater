package com.pptupdater.ui;

import atlantafx.base.theme.Styles;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.javafx.FontIcon;

/** Shared building blocks for a consistent look: page header, card, empty state. */
final class Ui {

    private Ui() {
    }

    /** Page header: title and subtitle on the left, actions on the right. */
    static HBox pageHeader(Label title, Node subtitle, Node... actions) {
        title.getStyleClass().add(Styles.TITLE_2);
        VBox text = subtitle == null ? new VBox(title) : new VBox(4, title, subtitle);
        // the text takes the rest and may wrap; actions always keep their full width
        HBox.setHgrow(text, Priority.ALWAYS);
        text.setMinWidth(0);
        text.setMaxWidth(Double.MAX_VALUE);
        HBox header = new HBox(10, text);
        for (Node action : actions) {
            if (action instanceof Region r) {
                r.setMinWidth(Region.USE_PREF_SIZE);
            }
            header.getChildren().add(action);
        }
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("page-header");
        return header;
    }

    /**
     * Lets a text wrap and always gives it the full height; otherwise JavaFX cuts wrapping labels in
     * VBox, table cells and message bars after the first line with "…".
     */
    static <T extends Label> T wrap(T label) {
        label.setWrapText(true);
        label.setMinHeight(Region.USE_PREF_SIZE);
        return label;
    }

    static Label subtitle(String text) {
        Label label = new Label(text);
        label.getStyleClass().add(Styles.TEXT_MUTED);
        label.setWrapText(true);
        return label;
    }

    /** Section as a card with a heading and an optional hint. */
    static VBox card(String title, String hint, Node... content) {
        VBox card = new VBox(12);
        card.getStyleClass().add("card");
        if (title != null) {
            Label heading = new Label(title);
            heading.getStyleClass().add("card-title");
            if (hint != null) {
                Label h = new Label(hint);
                h.setWrapText(true);
                h.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
                card.getChildren().add(new VBox(2, heading, h));
            } else {
                card.getChildren().add(heading);
            }
        }
        card.getChildren().addAll(content);
        return card;
    }

    /** Empty state: large icon, title, explanation and optionally a button that helps further. */
    static VBox emptyState(Ikon icon, String title, String text, Button action) {
        FontIcon graphic = Icons.of(icon);
        graphic.getStyleClass().add("empty-icon");
        Label heading = new Label(title);
        heading.getStyleClass().add(Styles.TITLE_4);
        Label body = new Label(text);
        body.setWrapText(true);
        body.setMaxWidth(420);
        body.getStyleClass().add(Styles.TEXT_MUTED);
        body.setStyle("-fx-text-alignment: center");
        VBox box = new VBox(10, graphic, heading, body);
        if (action != null) {
            action.getStyleClass().add(Styles.ACCENT);
            VBox.setMargin(action, new javafx.geometry.Insets(6, 0, 0, 0));
            box.getChildren().add(action);
        }
        box.setAlignment(Pos.CENTER);
        box.getStyleClass().add("empty-state");
        return box;
    }

    /** Small empty state, e.g. as the placeholder of a list or table. */
    static VBox emptyHint(Ikon icon, String text) {
        FontIcon graphic = Icons.of(icon);
        graphic.getStyleClass().add("empty-icon-small");
        Label body = new Label(text);
        body.setWrapText(true);
        body.getStyleClass().add(Styles.TEXT_MUTED);
        VBox box = new VBox(6, graphic, body);
        box.setAlignment(Pos.CENTER);
        return box;
    }

    /** Entry of a context menu (right-click) with an icon. */
    static javafx.scene.control.MenuItem menuItem(String id, String text, Ikon icon, Runnable action) {
        javafx.scene.control.MenuItem item = new javafx.scene.control.MenuItem(text, Icons.of(icon, 15));
        item.setId(id);
        item.setOnAction(e -> action.run());
        return item;
    }

    /**
     * Context menu for a list or table. Right-click first selects the row below it (as in the
     * Windows Explorer); {@code beforeShow} can enable or disable entries before showing.
     */
    static javafx.scene.control.ContextMenu contextMenu(javafx.scene.control.Control control, Runnable beforeShow,
                                                         javafx.scene.control.MenuItem... items) {
        javafx.scene.control.ContextMenu menu = new javafx.scene.control.ContextMenu(items);
        menu.setOnShowing(e -> beforeShow.run());
        control.setContextMenu(menu);
        return menu;
    }
}
