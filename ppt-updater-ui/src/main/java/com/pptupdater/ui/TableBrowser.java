package com.pptupdater.ui;

import static com.pptupdater.core.i18n.I18n.tr;

import atlantafx.base.theme.Styles;
import com.pptupdater.core.data.TableInfo;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/**
 * Tabellen und Spalten einer Datenquelle mit Filter; Doppelklick (oder Enter) fügt den Namen in die Abfrage ein.
 */
final class TableBrowser extends VBox {

    private final TreeView<String> tree = new TreeView<>();
    private final TextField filter = new TextField();
    private final Label status = new Label();
    private final Consumer<String> insert;
    private List<TableInfo> tables = List.of();

    /**
     * @param idPrefix Präfix der IDs ({@code table} → {@code tableTree}, {@code tableFilter}, {@code tableStatus})
     * @param insert   fügt den gewählten Namen ein
     */
    TableBrowser(String idPrefix, Consumer<String> insert) {
        super(6);
        this.insert = insert;
        tree.setId(idPrefix + "Tree");
        tree.setShowRoot(false);
        tree.setPrefHeight(180);
        tree.setRoot(new TreeItem<>());
        filter.setId(idPrefix + "Filter");
        filter.setPromptText(tr("Filtern …"));
        filter.textProperty().addListener((o, a, v) -> fill());
        tree.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2) {
                insertSelected();
            }
        });
        tree.setOnKeyPressed(e -> {
            if (e.getCode() == javafx.scene.input.KeyCode.ENTER) {
                insertSelected();
                e.consume();
            }
        });
        Label hint = new Label(tr("Doppelklick fügt den Namen an der Cursorposition in die Abfrage ein."));
        hint.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
        hint.setWrapText(true);
        status.setId(idPrefix + "Status");
        status.setWrapText(true);
        status.getStyleClass().add(Styles.TEXT_SMALL);
        VBox.setVgrow(tree, Priority.ALWAYS);
        getChildren().setAll(filter, status, tree, hint);
    }

    private void insertSelected() {
        TreeItem<String> item = tree.getSelectionModel().getSelectedItem();
        if (item != null && item.getValue() != null) {
            insert.accept(item.getValue().toLowerCase(Locale.ROOT));
        }
    }

    TreeView<String> tree() {
        return tree;
    }

    /** Stand aus dem Cache anzeigen. */
    void show(String sourceId, SchemaCache.State state) {
        if (sourceId == null) {
            status.setText(tr("Zuerst eine Datenquelle wählen."));
            tables = List.of();
        } else if (state.loading()) {
            status.setText(tr("Lade Tabellen …"));
            tables = List.of();
        } else if (state.error() != null) {
            status.setText(state.error());
            tables = List.of();
        } else {
            tables = state.tables();
            status.setText(tables.isEmpty() ? tr("Keine Tabellen gefunden.")
                    : tables.size() == 1 ? tr("1 Tabelle") : tr("%d Tabellen", tables.size()));
        }
        fill();
    }

    private void fill() {
        String text = filter.getText() == null ? "" : filter.getText().strip().toLowerCase(Locale.ROOT);
        var root = tree.getRoot();
        root.getChildren().clear();
        for (TableInfo t : tables) {
            boolean tableMatches = t.name().toLowerCase(Locale.ROOT).contains(text);
            List<String> cols = t.columns().stream()
                    .filter(c -> tableMatches || c.toLowerCase(Locale.ROOT).contains(text)).toList();
            if (!tableMatches && cols.isEmpty()) {
                continue;
            }
            var item = new TreeItem<>(t.name());
            cols.forEach(c -> item.getChildren().add(new TreeItem<>(c)));
            item.setExpanded(!text.isEmpty() && !tableMatches);
            root.getChildren().add(item);
        }
    }
}
