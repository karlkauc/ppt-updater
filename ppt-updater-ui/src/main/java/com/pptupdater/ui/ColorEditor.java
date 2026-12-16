package com.pptupdater.ui;

import static com.pptupdater.core.i18n.I18n.tr;

import atlantafx.base.theme.Styles;
import com.pptupdater.core.config.ColorConfig;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import org.kordamp.ikonli.feather.Feather;

/**
 * Editor für CI-Farben (benannte Farben, Palette, feste Farben je Reihe und Kategorie), genutzt von der Seite
 * „Farben“ ({@code colors.json}) und vom Reiter „Farben“ einer Präsentation. Geerbte Farben (z. B. die zentralen
 * für eine Präsentation) stehen in den Auswahllisten und färben die Vorschau, werden aber nicht bearbeitet.
 */
final class ColorEditor extends VBox {

    /** Benannte Farbe (Zeile im Abschnitt „Farben“). */
    private static final class Named {
        String name;
        String hex;

        Named(String name, String hex) {
            this.name = name;
            this.hex = hex;
        }
    }

    /** Zuordnung Name → Farbe (Reihe, Kategorie) bzw. Palette (ohne Namen). */
    private static final class Assignment {
        String key;
        String color;

        Assignment(String key, String color) {
            this.key = key;
            this.color = color;
        }
    }

    private final String ids;
    private final Runnable onChange;
    private ColorConfig inherited = ColorConfig.EMPTY;
    private final List<Named> colors = new ArrayList<>();
    private final List<Assignment> palette = new ArrayList<>();
    private final List<Assignment> series = new ArrayList<>();
    private final List<Assignment> categories = new ArrayList<>();
    private final VBox colorRows = new VBox(8);
    private final VBox paletteRows = new VBox(8);
    private final VBox seriesRows = new VBox(8);
    private final VBox categoryRows = new VBox(8);
    private final HBox paletteStrip = new HBox(4);

    /**
     * @param ids      Vorsilbe der Element-IDs (für Tests; leer auf der Seite „Farben“)
     * @param onChange nach jeder Änderung
     * @param hints    Hinweise unter den Überschriften: Farben, Palette, Reihen, Kategorien
     */
    ColorEditor(String ids, Runnable onChange, List<String> hints) {
        super(16);
        this.ids = ids;
        this.onChange = onChange;
        paletteStrip.setId(ids + "paletteStrip");
        paletteStrip.setAlignment(Pos.CENTER_LEFT);
        getChildren().addAll(
                Ui.card(tr("Farben"), hints.get(0), colorRows, addRowButton("addColor", tr("Farbe hinzufügen"),
                        this::addColor)),
                Ui.card(tr("Palette für neue Reihen"), hints.get(1), paletteStrip, paletteRows,
                        addRowButton("addPalette", tr("Palettenfarbe hinzufügen"), () -> {
                            List<String> names = names();
                            palette.add(new Assignment(null, names.isEmpty() ? "" : names.getFirst()));
                            changed(true);
                        })),
                Ui.card(tr("Feste Farben je Reihe"), hints.get(2), seriesRows,
                        addRowButton("addSeriesColor", tr("Reihe hinzufügen"), () -> {
                            series.add(new Assignment("", ""));
                            changed(true);
                        })),
                Ui.card(tr("Feste Farben je Kategorie"), hints.get(3), categoryRows,
                        addRowButton("addCategoryColor", tr("Kategorie hinzufügen"), () -> {
                            categories.add(new Assignment("", ""));
                            changed(true);
                        })));
    }

    /** Zeigt die Farben (ohne Änderungsmeldung). */
    void setValue(ColorConfig config) {
        colors.clear();
        palette.clear();
        series.clear();
        categories.clear();
        ColorConfig c = config == null ? ColorConfig.EMPTY : config;
        c.colors().forEach((n, h) -> colors.add(new Named(n, h.strip().replace("#", "").toUpperCase(Locale.ROOT))));
        c.palette().forEach(p -> palette.add(new Assignment(null, p)));
        c.series().forEach((k, v) -> series.add(new Assignment(k, v)));
        c.categories().forEach((k, v) -> categories.add(new Assignment(k, v)));
        rebuild();
    }

    /** Geerbte Farben (Auswahl und Vorschau). */
    void setInherited(ColorConfig colors) {
        inherited = colors == null ? ColorConfig.EMPTY : colors;
        rebuild();
    }

    /** Wirksame Farben: geerbte, ergänzt durch die bearbeiteten. */
    ColorConfig context() {
        return inherited.merge(value());
    }

    int colorCount() {
        return colors.size();
    }

    /** true, wenn eine Farbe ohne Namen eingetragen ist. */
    boolean hasUnnamed() {
        return colors.stream().anyMatch(c -> c.name == null || c.name.isEmpty());
    }

    /** Farbnamen für die Auswahllisten: eigene und geerbte. */
    private List<String> names() {
        java.util.LinkedHashSet<String> names = new java.util.LinkedHashSet<>();
        colors.stream().map(c -> c.name).filter(n -> n != null && !n.isEmpty()).forEach(names::add);
        names.addAll(inherited.colors().keySet());
        return List.copyOf(names);
    }

    private Button addRowButton(String id, String text, Runnable action) {
        Button button = new Button(text, Icons.of(Feather.PLUS));
        button.setId(ids + id);
        button.setOnAction(e -> action.run());
        return button;
    }

    void addColor() {
        colors.add(new Named(uniqueName(), "808080"));
        changed(true);
        // Fokus ins Namensfeld der neuen Zeile
        Node last = colorRows.getChildren().isEmpty() ? null : colorRows.getChildren().getLast();
        if (last instanceof HBox row) {
            row.getChildren().stream().filter(TextField.class::isInstance).findFirst().ifPresent(Node::requestFocus);
        }
    }

    private String uniqueName() {
        for (int i = 1; ; i++) {
            String name = "farbe-" + i;
            if (colors.stream().noneMatch(c -> name.equalsIgnoreCase(c.name))) {
                return name;
            }
        }
    }

    /** Baut alle Zeilen aus dem Modell neu auf (nach Hinzufügen, Entfernen, Verschieben, Laden). */
    private void rebuild() {
        colorRows.getChildren().clear();
        for (int i = 0; i < colors.size(); i++) {
            colorRows.getChildren().add(colorRow(colors.get(i), i));
        }
        rebuildAssignments(paletteRows, palette, "palette", false);
        rebuildAssignments(seriesRows, series, "series", true);
        rebuildAssignments(categoryRows, categories, "category", true);
        updateSwatches();
    }

    private Node colorRow(Named c, int index) {
        ColorPicker picker = new ColorPicker(toColor(c.hex).orElse(Color.GRAY));
        picker.setId(ids + "color-picker-" + index);
        picker.getStyleClass().add(ColorPicker.STYLE_CLASS_BUTTON);
        picker.setPrefWidth(48);
        TextField name = new TextField(c.name);
        name.setId(ids + "color-name-" + index);
        name.setPrefWidth(220);
        TextField hex = new TextField(c.hex);
        hex.setId(ids + "color-hex-" + index);
        hex.setPrefWidth(110);
        hex.setPromptText("RRGGBB");
        name.textProperty().addListener((o, a, v) -> {
            String old = c.name;
            c.name = v.strip();
            renameReferences(old, c.name);
            changed(false);
        });
        hex.textProperty().addListener((o, a, v) -> {
            c.hex = v.strip().replace("#", "").toUpperCase(Locale.ROOT);
            toColor(c.hex).ifPresent(color -> {
                if (!color.equals(picker.getValue())) {
                    picker.setValue(color);
                }
            });
            changed(false);
        });
        picker.valueProperty().addListener((o, a, v) -> {
            String value = toHex(v);
            if (!value.equalsIgnoreCase(hex.getText().strip().replace("#", ""))) {
                hex.setText(value);
            }
        });
        HBox row = new HBox(8, picker, name, hex, move(colors, index, -1, "color"), move(colors, index, 1, "color"),
                remove(() -> colors.remove(c), ids + "color-remove-" + index));
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    /** Name in Palette und Zuordnungen mitziehen, wenn eine Farbe umbenannt wird. */
    private void renameReferences(String old, String now) {
        if (old == null || old.isEmpty() || old.equals(now)) {
            return;
        }
        for (List<Assignment> list : List.of(palette, series, categories)) {
            list.stream().filter(a -> old.equalsIgnoreCase(a.color)).forEach(a -> a.color = now);
        }
        rebuildAssignments(paletteRows, palette, "palette", false);
        rebuildAssignments(seriesRows, series, "series", true);
        rebuildAssignments(categoryRows, categories, "category", true);
    }

    private void rebuildAssignments(VBox box, List<Assignment> list, String prefix, boolean keyed) {
        box.getChildren().clear();
        for (int i = 0; i < list.size(); i++) {
            Assignment a = list.get(i);
            List<Node> cells = new ArrayList<>();
            if (keyed) {
                TextField key = new TextField(a.key);
                key.setId(ids + prefix + "-key-" + i);
                key.setPrefWidth(220);
                key.setPromptText(prefix.equals("series") ? tr("Reihenname, z. B. Benchmark")
                        : tr("Kategorie, z. B. Aktien"));
                key.textProperty().addListener((o, x, v) -> {
                    a.key = v.strip();
                    changed(false);
                });
                cells.add(key);
            }
            ComboBox<String> color = new ComboBox<>(FXCollections.observableArrayList(names()));
            color.setId(ids + prefix + "-color-" + i);
            color.setEditable(true);
            color.setPrefWidth(180);
            color.setPromptText(tr("Farbname oder RRGGBB"));
            color.setValue(a.color);
            color.getEditor().setText(a.color);
            Region swatch = swatch(a.color);
            color.getEditor().textProperty().addListener((o, x, v) -> {
                a.color = v.strip();
                updateSwatch(swatch, a.color);
                changed(false);
            });
            color.valueProperty().addListener((o, x, v) -> {
                if (v != null && !v.equals(color.getEditor().getText())) {
                    color.getEditor().setText(v);
                }
            });
            cells.add(swatch);
            cells.add(color);
            if (!keyed) {
                cells.add(move(list, i, -1, prefix));
                cells.add(move(list, i, 1, prefix));
            }
            cells.add(remove(() -> list.remove(a), ids + prefix + "-remove-" + i));
            HBox row = new HBox(8, cells.toArray(Node[]::new));
            row.setAlignment(Pos.CENTER_LEFT);
            box.getChildren().add(row);
        }
    }

    private <T> Button move(List<T> list, int index, int delta, String prefix) {
        Button button = new Button(null, Icons.of(delta < 0 ? Feather.ARROW_UP : Feather.ARROW_DOWN));
        button.getStyleClass().addAll(Styles.BUTTON_ICON, Styles.FLAT);
        button.setId(ids + prefix + (delta < 0 ? "-up-" : "-down-") + index);
        button.setTooltip(new Tooltip(delta < 0 ? tr("Nach oben") : tr("Nach unten")));
        int target = index + delta;
        button.setDisable(target < 0 || target >= list.size());
        button.setOnAction(e -> {
            T item = list.remove(index);
            list.add(target, item);
            changed(true);
        });
        return button;
    }

    private Button remove(Runnable action, String id) {
        Button button = new Button(null, Icons.of(Feather.X));
        button.getStyleClass().addAll(Styles.BUTTON_ICON, Styles.FLAT);
        button.setId(id);
        button.setTooltip(new Tooltip(tr("Entfernen")));
        button.setOnAction(e -> {
            action.run();
            changed(true);
        });
        return button;
    }

    private Region swatch(String value) {
        Region swatch = new Region();
        swatch.getStyleClass().add("color-swatch");
        swatch.setMinSize(22, 22);
        swatch.setPrefSize(22, 22);
        updateSwatch(swatch, value);
        return swatch;
    }

    private void updateSwatch(Region swatch, String value) {
        Optional<String> hex = context().resolve(value);
        swatch.setStyle(hex.map(h -> "-fx-background-color: #" + h + ";").orElse(""));
        swatch.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("unknown"), hex.isEmpty());
        Tooltip.install(swatch, new Tooltip(hex.map(h -> "#" + h).orElse(tr("Unbekannte Farbe"))));
    }

    /** Vorschau der Palette und Farbfelder der Zuordnungen nach einer Änderung. */
    private void updateSwatches() {
        paletteStrip.getChildren().clear();
        List<String> effective = context().effectivePalette();
        for (int i = 0; i < effective.size(); i++) {
            Region s = swatch(effective.get(i));
            s.setMinSize(36, 22);
            s.setPrefSize(36, 22);
            paletteStrip.getChildren().add(s);
        }
        if (effective.isEmpty()) {
            Label none = new Label(tr("Keine Palette: neue Reihen erhalten die Akzentfarben des Designs der Vorlage."));
            none.setId(ids + "paletteNone");
            none.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
            paletteStrip.getChildren().add(none);
        }
        for (VBox box : List.of(paletteRows, seriesRows, categoryRows)) {
            for (Node row : box.getChildren()) {
                if (row instanceof HBox h) {
                    Region swatch = null;
                    String value = null;
                    for (Node n : h.getChildren()) {
                        if (n instanceof Region r && r.getStyleClass().contains("color-swatch")) {
                            swatch = r;
                        } else if (n instanceof ComboBox<?> c) {
                            value = c.getEditor().getText();
                        }
                    }
                    if (swatch != null) {
                        updateSwatch(swatch, value);
                    }
                }
            }
        }
    }

    // --- Modell --------------------------------------------------------------------------------

    /** Stand des Formulars als Konfiguration (leere Zeilen werden übergangen). */
    ColorConfig value() {
        Map<String, String> named = new LinkedHashMap<>();
        colors.stream().filter(c -> c.name != null && !c.name.isEmpty())
                .forEach(c -> named.put(c.name, c.hex == null ? "" : c.hex));
        List<String> pal = palette.stream().map(a -> a.color).filter(v -> v != null && !v.isBlank()).toList();
        return new ColorConfig(named, pal, map(series), map(categories));
    }

    private static Map<String, String> map(List<Assignment> list) {
        Map<String, String> map = new LinkedHashMap<>();
        list.stream().filter(a -> a.key != null && !a.key.isBlank() && a.color != null && !a.color.isBlank())
                .forEach(a -> map.put(a.key, a.color));
        return map;
    }

    /** Nach einer Änderung: bei neuen oder entfernten Zeilen alles neu aufbauen, dann melden. */
    private void changed(boolean structural) {
        if (structural) {
            rebuild();
        } else {
            updateSwatches();
        }
        onChange.run();
    }

    // --- Umrechnung ----------------------------------------------------------------------------

    static Optional<Color> toColor(String hex) {
        return ColorConfig.isHex(hex) ? Optional.of(Color.web("#" + hex.strip().replace("#", ""))) : Optional.empty();
    }

    static String toHex(Color c) {
        return String.format(Locale.ROOT, "%02X%02X%02X", Math.round(c.getRed() * 255),
                Math.round(c.getGreen() * 255), Math.round(c.getBlue() * 255));
    }}
