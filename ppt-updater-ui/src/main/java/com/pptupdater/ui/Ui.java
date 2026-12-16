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

/** Gemeinsame Bausteine für ein einheitliches Erscheinungsbild: Seitenkopf, Karte, leerer Zustand. */
final class Ui {

    private Ui() {
    }

    /** Seitenkopf: Titel und Untertitel links, Aktionen rechts. */
    static HBox pageHeader(Label title, Node subtitle, Node... actions) {
        title.getStyleClass().add(Styles.TITLE_2);
        VBox text = subtitle == null ? new VBox(title) : new VBox(4, title, subtitle);
        // Text nimmt den Rest und darf umbrechen; Aktionen behalten immer ihre volle Breite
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
     * Lässt einen Text umbrechen und gibt ihm immer die volle Höhe; sonst kürzt JavaFX umbrechende Labels in
     * VBox, Tabellenzellen und Meldungsleisten nach der ersten Zeile mit „…“.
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

    /** Abschnitt als Karte mit Überschrift und optionalem Hinweis. */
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

    /** Leerer Zustand: großes Symbol, Titel, Erklärung und optional ein Knopf, der weiterhilft. */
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

    /** Kleiner leerer Zustand, z. B. als Platzhalter einer Liste oder Tabelle. */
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

    /** Eintrag eines Kontextmenüs (Rechtsklick) mit Symbol. */
    static javafx.scene.control.MenuItem menuItem(String id, String text, Ikon icon, Runnable action) {
        javafx.scene.control.MenuItem item = new javafx.scene.control.MenuItem(text, Icons.of(icon, 15));
        item.setId(id);
        item.setOnAction(e -> action.run());
        return item;
    }

    /**
     * Kontextmenü für eine Liste oder Tabelle. Rechtsklick wählt vorher die Zeile darunter aus (wie im
     * Windows-Explorer); {@code beforeShow} kann Einträge vor dem Anzeigen aktivieren oder deaktivieren.
     */
    static javafx.scene.control.ContextMenu contextMenu(javafx.scene.control.Control control, Runnable beforeShow,
                                                         javafx.scene.control.MenuItem... items) {
        javafx.scene.control.ContextMenu menu = new javafx.scene.control.ContextMenu(items);
        menu.setOnShowing(e -> beforeShow.run());
        control.setContextMenu(menu);
        return menu;
    }
}
