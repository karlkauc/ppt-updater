package com.pptupdater.ui;

import static com.pptupdater.core.i18n.I18n.tr;

import atlantafx.base.theme.Styles;
import com.pptupdater.core.config.ColumnSpec;
import com.pptupdater.core.format.ValueFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.feather.Feather;

/**
 * Liste von Spalten eines Bindings (Tabellen-Spalten mit Format bzw. Reihen-Spalten eines Charts) als Zeilen statt
 * Freitext: Spalte aus dem Ergebnis von „Abfrage testen“ wählen, Format aus Vorlagen, Beispielwert, Reihenfolge.
 * Gespeichert wird wie bisher {@code name} bzw. {@code name:format}.
 */
final class ColumnListEditor extends VBox {

    /** Formatvorlage mit lesbarem Namen. */
    record Preset(String label, String pattern) {
        @Override
        public String toString() {
            return label;
        }
    }

    static List<Preset> presets() {
        return List.of(
                new Preset(tr("Standard"), ""),
                new Preset(tr("Ganzzahl (1.234)"), "#,##0"),
                new Preset(tr("Zahl (1.234,56)"), "#,##0.00"),
                new Preset(tr("Zahl, 1 Stelle (1.234,6)"), "#,##0.0"),
                new Preset(tr("Prozent (12,34%)"), "0.00%"),
                new Preset(tr("Prozent, 1 Stelle (12,3%)"), "0.0%"),
                new Preset(tr("Datum (31.10.2026)"), "dd.MM.yyyy"),
                new Preset(tr("Monat (Okt. 26)"), "MMM yy"));
    }

    private static final class Row {
        String name;
        String format;

        Row(String name, String format) {
            this.name = name;
            this.format = format;
        }

        String spec() {
            return format == null || format.isBlank() ? name : name + ":" + format;
        }
    }

    private final String ids;
    private final boolean withFormat;
    private final java.util.function.Supplier<Dialogs> dialogs;
    private final Consumer<List<String>> onChange;
    private final List<Row> rows = new ArrayList<>();
    private final VBox rowBox = new VBox(6);
    private final Label empty = new Label();
    private final Button fromQuery = new Button(tr("Alle aus Abfrage übernehmen"), Icons.of(Feather.DOWNLOAD));
    private List<String> resultColumns = List.of();
    private List<Object> firstRow = List.of();
    private ValueFormatter formatter = new ValueFormatter();
    private boolean updating;

    /**
     * @param ids        Vorsilbe der Element-IDs, z. B. {@code binding-columns}
     * @param withFormat Format-Spalte anzeigen (Tabellen); ohne bei Reihen-Spalten
     * @param emptyHint  Hinweis, wenn die Liste leer ist
     */
    ColumnListEditor(String ids, boolean withFormat, String emptyHint, java.util.function.Supplier<Dialogs> dialogs,
                     Consumer<List<String>> onChange) {
        super(6);
        this.ids = ids;
        this.withFormat = withFormat;
        this.dialogs = dialogs;
        this.onChange = onChange;
        setId(ids);
        empty.setText(emptyHint);
        empty.setWrapText(true);
        empty.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
        Button add = new Button(tr("Spalte hinzufügen"), Icons.of(Feather.PLUS));
        add.setId(ids + "-add");
        add.setOnAction(e -> {
            rows.add(new Row("", null));
            changed(true);
            focusLast();
        });
        fromQuery.setId(ids + "-fromQuery");
        fromQuery.setTooltip(new Tooltip(tr("Alle Spalten aus dem Ergebnis von „Abfrage testen“ in ihrer Reihenfolge")));
        fromQuery.setDisable(true);
        fromQuery.setOnAction(e -> takeAllFromQuery());
        HBox buttons = new HBox(8, add, fromQuery);
        buttons.setAlignment(Pos.CENTER_LEFT);
        getChildren().addAll(rowBox, empty, buttons);
        rebuild();
    }

    /** Zeigt die Spalten (ohne Änderungsmeldung). */
    void setValue(List<String> specs) {
        rows.clear();
        for (String s : specs == null ? List.<String>of() : specs) {
            if (withFormat) {
                ColumnSpec spec = ColumnSpec.parse(s);
                rows.add(new Row(spec.column(), spec.format()));
            } else {
                rows.add(new Row(s.strip(), null));
            }
        }
        rebuild();
    }

    /** Setzt die Spalten wie eine Eingabe des Anwenders (mit Änderungsmeldung). */
    void edit(List<String> specs) {
        setValue(specs);
        onChange.accept(value());
    }

    List<String> value() {
        return rows.stream().filter(r -> r.name != null && !r.name.isBlank()).map(Row::spec).toList();
    }

    /** Ergebnis von „Abfrage testen“: Spalten als Auswahl, erste Zeile für die Beispielwerte. */
    void setResult(List<String> columns, List<Object> first, ValueFormatter valueFormatter) {
        resultColumns = columns == null ? List.of() : List.copyOf(columns);
        firstRow = first == null ? List.of() : new ArrayList<>(first);
        formatter = valueFormatter == null ? new ValueFormatter() : valueFormatter;
        fromQuery.setDisable(resultColumns.isEmpty());
        rebuild();
    }

    private void takeAllFromQuery() {
        if (!value().isEmpty() && !dialogs.get().confirm(tr("Spalten übernehmen"),
                tr("Die vorhandenen Spalten durch alle Spalten der Abfrage ersetzen?"), tr("Ersetzen"))) {
            return;
        }
        rows.clear();
        resultColumns.forEach(c -> rows.add(new Row(c.toLowerCase(Locale.ROOT), null)));
        changed(true);
    }

    private void changed(boolean structural) {
        if (structural) {
            rebuild();
        }
        if (!updating) {
            onChange.accept(value());
        }
    }

    private void focusLast() {
        if (!rowBox.getChildren().isEmpty()) {
            Node first = rowBox.getChildren().getLast().lookup(".combo-box-base");
            if (first != null) {
                first.requestFocus();
            }
        }
    }

    private void rebuild() {
        updating = true;
        try {
            rowBox.getChildren().clear();
            for (int i = 0; i < rows.size(); i++) {
                rowBox.getChildren().add(row(rows.get(i), i));
            }
            empty.setVisible(rows.isEmpty());
            empty.setManaged(rows.isEmpty());
        } finally {
            updating = false;
        }
    }

    private Node row(Row r, int index) {
        ComboBox<String> name = new ComboBox<>(FXCollections.observableArrayList(
                resultColumns.stream().map(c -> c.toLowerCase(Locale.ROOT)).toList()));
        name.setId(ids + "-name-" + index);
        name.setEditable(true);
        name.setPrefWidth(190);
        name.setMinWidth(150);
        name.setPromptText(tr("Spalte"));
        name.getEditor().setText(r.name == null ? "" : r.name);
        Label example = new Label();
        example.setId(ids + "-example-" + index);
        example.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
        example.setMinWidth(Region.USE_PREF_SIZE);
        name.getEditor().textProperty().addListener((o, a, v) -> {
            r.name = v.strip();
            mark(name, r);
            showExample(example, r);
            changed(false);
        });
        name.valueProperty().addListener((o, a, v) -> {
            if (v != null && !v.equals(name.getEditor().getText())) {
                name.getEditor().setText(v);
            }
        });
        mark(name, r);
        List<Node> cells = new ArrayList<>(List.of(name));
        javafx.scene.control.CheckBox dash = null;
        if (withFormat) {
            ComboBox<Preset> format = new ComboBox<>(FXCollections.observableArrayList(presets()));
            format.setId(ids + "-format-" + index);
            format.setEditable(true);
            format.setPrefWidth(170);
            format.setMinWidth(130);
            format.setPromptText(tr("Format"));
            format.setTooltip(new Tooltip(tr("Vorlage wählen oder eigenes Format eingeben, z. B. #,##0.00 oder "
                    + "dd.MM.yyyy; mit |- erscheint „-“ bei leeren Werten")));
            format.setConverter(new javafx.util.StringConverter<>() {
                @Override
                public String toString(Preset p) {
                    return p == null ? "" : p.pattern();
                }

                @Override
                public Preset fromString(String s) {
                    return new Preset(s, s);
                }
            });
            // Liste zeigt Name und Muster, das Feld nur das Muster
            format.setCellFactory(lv -> new javafx.scene.control.ListCell<>() {
                @Override
                protected void updateItem(Preset p, boolean isEmpty) {
                    super.updateItem(p, isEmpty);
                    setText(isEmpty || p == null ? null
                            : p.pattern().isEmpty() ? p.label() : p.label() + "   " + p.pattern());
                }
            });
            format.getEditor().setText(r.format == null ? "" : r.format);
            format.getEditor().textProperty().addListener((o, a, v) -> {
                r.format = v == null || v.isBlank() ? null : v.strip();
                showExample(example, r);
                changed(false);
            });
            format.valueProperty().addListener((o, a, v) -> {
                if (v != null && !v.pattern().equals(format.getEditor().getText())) {
                    format.getEditor().setText(v.pattern());
                }
            });
            dash = new javafx.scene.control.CheckBox(tr("leer als „-“"));
            dash.setId(ids + "-dash-" + index);
            dash.setSelected(r.format != null && r.format.endsWith("|-"));
            dash.selectedProperty().addListener((o, a, v) -> {
                String f = format.getEditor().getText() == null ? "" : format.getEditor().getText().strip();
                f = f.endsWith("|-") ? f.substring(0, f.length() - 2) : f;
                format.getEditor().setText(v ? f + "|-" : f);
            });
            dash.setMinWidth(Region.USE_PREF_SIZE);
            cells.add(format);
        }
        showExample(example, r);
        if (!withFormat) {
            cells.add(example);
        }
        cells.add(move(index, -1));
        cells.add(move(index, 1));
        Button remove = iconButton(Feather.X, tr("Entfernen"), ids + "-remove-" + index);
        remove.setOnAction(e -> {
            rows.remove(index);
            changed(true);
        });
        cells.add(remove);
        HBox box = new HBox(6, cells.toArray(Node[]::new));
        box.setAlignment(Pos.CENTER_LEFT);
        if (!withFormat) {
            return box;
        }
        // zweite Ebene: leere Werte und Beispiel, damit Spalte und Format genug Platz haben
        HBox details = new HBox(12, dash, example);
        details.setAlignment(Pos.CENTER_LEFT);
        details.setPadding(new javafx.geometry.Insets(0, 0, 4, 4));
        VBox row = new VBox(2, box, details);
        return row;
    }

    /** Spalte, die im getesteten Ergebnis fehlt, rot markieren. */
    private void mark(ComboBox<String> name, Row r) {
        boolean unknown = !resultColumns.isEmpty() && r.name != null && !r.name.isBlank()
                && resultColumns.stream().noneMatch(c -> c.equalsIgnoreCase(r.name));
        name.pseudoClassStateChanged(Styles.STATE_DANGER, unknown);
        name.setTooltip(unknown ? new Tooltip(tr("Spalte fehlt im Ergebnis von „Abfrage testen“")) : null);
    }

    /** Beispiel mit dem Wert der ersten Ergebniszeile im gewählten Format. */
    private void showExample(Label example, Row r) {
        example.getStyleClass().remove(Styles.DANGER);
        int i = -1;
        for (int c = 0; c < resultColumns.size(); c++) {
            if (r.name != null && resultColumns.get(c).equalsIgnoreCase(r.name)) {
                i = c;
            }
        }
        if (i < 0 || i >= firstRow.size()) {
            example.setText("");
            return;
        }
        try {
            String text = formatter.format(firstRow.get(i), withFormat ? r.format : null);
            example.setText("= " + (text.isEmpty() ? tr("(leer)") : text));
        } catch (IllegalArgumentException e) {
            example.setText(tr("Format ungültig"));
            example.setTooltip(new Tooltip(e.getMessage()));
            example.getStyleClass().add(Styles.DANGER);
        }
    }

    private Button move(int index, int delta) {
        Button button = iconButton(delta < 0 ? Feather.ARROW_UP : Feather.ARROW_DOWN,
                delta < 0 ? tr("Nach oben") : tr("Nach unten"), ids + (delta < 0 ? "-up-" : "-down-") + index);
        int target = index + delta;
        button.setDisable(target < 0 || target >= rows.size());
        button.setOnAction(e -> {
            rows.add(target, rows.remove(index));
            changed(true);
        });
        return button;
    }

    private static Button iconButton(Feather icon, String tooltip, String id) {
        Button button = new Button(null, Icons.of(icon));
        button.getStyleClass().addAll(Styles.BUTTON_ICON, Styles.FLAT);
        button.setTooltip(new Tooltip(tooltip));
        button.setId(id);
        return button;
    }
}
