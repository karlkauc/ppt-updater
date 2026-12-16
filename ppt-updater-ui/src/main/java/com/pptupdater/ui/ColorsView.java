package com.pptupdater.ui;

import static com.pptupdater.core.i18n.I18n.tr;

import atlantafx.base.theme.Styles;
import com.pptupdater.core.config.ColorConfig;
import com.pptupdater.core.config.ConfigException;
import com.pptupdater.core.config.ConfigLoader;
import com.pptupdater.core.workspace.Workspace;
import java.io.IOException;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.feather.Feather;

/**
 * Seite „Farben“: bearbeitet die CI-Farben in {@code farben.json} neben der {@code datasources.json} – benannte
 * Farben, Palette für neue Chart-Reihen und feste Farben je Reihe und Kategorie.
 */
final class ColorsView extends BorderPane implements Refreshable, PageActions, RibbonPage, UnsavedChanges {

    private final Workspace workspace;
    private final Dialogs dialogs;
    private final Toasts toasts;
    private final BooleanProperty dirty = new SimpleBooleanProperty(false);
    private final StringProperty detail = new SimpleStringProperty("");
    private final Label banner = new Label();
    private final ColorEditor editor = new ColorEditor("", () -> changed(), List.of(
            tr("Name (Buchstaben, Ziffern, - und _) und Farbwert; die Namen gelten überall statt RRGGBB."),
            tr("Reihen, die beim Lauf zu einem Chart hinzukommen, erhalten die Farbe ihrer Position (dritte Reihe "
                    + "→ dritte Farbe). Leer: alle Farben oben in ihrer Reihenfolge."),
            tr("Gilt in allen Charts, z. B. Benchmark immer grau; auch für Reihen, die in der Vorlage schon "
                    + "eingefärbt sind. Groß-/Kleinschreibung egal."),
            tr("Für Charts mit einer Reihe (Torte, Ring, Balken), z. B. je Anlage- oder Risikoklasse.")));
    private final Button addButton = new Button();
    private final Button saveButton = new Button();
    private final Button discardButton = new Button();
    private final List<RibbonGroup> ribbonGroups;
    private FileTime loadedStamp;

    ColorsView(Workspace workspace, Dialogs dialogs, Toasts toasts) {
        this.workspace = workspace;
        this.dialogs = dialogs;
        this.toasts = toasts;
        getStyleClass().add("colors-view");
        setCenter(buildContent());
        ribbonGroups = buildRibbon();
        load();
    }

    // --- Menüband, Statusleiste, Tastenkürzel --------------------------------------------------

    private List<RibbonGroup> buildRibbon() {
        RibbonGroup.large(addButton, tr("Neue Farbe"), Feather.PLUS_CIRCLE);
        addButton.setId("ribbonAddColor");
        addButton.setOnAction(e -> editor.addColor());
        RibbonGroup.tip(addButton, tr("Neue Farbe"), tr("Strg+N"), tr("Benannte CI-Farbe anlegen."));
        RibbonGroup.large(saveButton, tr("Speichern"), Feather.SAVE);
        saveButton.getStyleClass().add("primary");
        saveButton.setId("saveColors");
        saveButton.disableProperty().bind(dirty.not());
        saveButton.setOnAction(e -> save());
        RibbonGroup.tip(saveButton, tr("Speichern"), tr("Strg+S"), tr("CI-Farben in farben.json speichern."));
        RibbonGroup.small(discardButton, tr("Verwerfen"), Feather.ROTATE_CCW);
        discardButton.setId("discardColors");
        discardButton.disableProperty().bind(dirty.not());
        discardButton.setOnAction(e -> load());
        RibbonGroup.tip(discardButton, tr("Änderungen verwerfen"), null,
                tr("Zum zuletzt gespeicherten Stand zurückkehren."));
        return List.of(new RibbonGroup(tr("Farben"), addButton),
                new RibbonGroup(tr("Speichern"), saveButton, RibbonGroup.stack(discardButton)));
    }

    @Override
    public List<RibbonGroup> ribbonGroups() {
        return ribbonGroups;
    }

    @Override
    public javafx.beans.value.ObservableValue<String> status() {
        return javafx.beans.binding.Bindings.when(dirty).then(tr("Ungespeicherte Änderungen"))
                .otherwise(StatusBar.ready());
    }

    @Override
    public javafx.beans.value.ObservableValue<String> detail() {
        return detail;
    }

    @Override
    public boolean createNew() {
        editor.addColor();
        return true;
    }

    @Override
    public void refresh() {
        if (!dirty.get()) {
            load();
        }
    }

    @Override
    public boolean isDirty() {
        return dirty.get();
    }

    @Override
    public String unsavedLabel() {
        return tr("CI-Farben");
    }

    // --- Aufbau --------------------------------------------------------------------------------

    private Node buildContent() {
        Label title = new Label(tr("CI-Farben"));
        Label intro = Ui.subtitle(tr("Farben des Corporate Designs für alle Präsentationen. Charts nutzen sie für "
                + "neue Reihen (Palette) und für feste Farben je Reihe und Kategorie; Formatregeln von Tabellen "
                + "können die Namen statt RRGGBB verwenden, z. B. color=ci-rot."));
        Label unsaved = new Label(tr("Ungespeicherte Änderungen"));
        unsaved.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.WARNING);
        unsaved.visibleProperty().bind(dirty);
        unsaved.managedProperty().bind(dirty);
        HBox header = Ui.pageHeader(title, new VBox(2, intro, unsaved));

        banner.setId("colorsBanner");
        Ui.wrap(banner);
        banner.setMaxWidth(Double.MAX_VALUE);
        hideBanner();

        VBox content = new VBox(16, header, banner, editor);
        content.setPadding(new javafx.geometry.Insets(24, 28, 24, 28));
        content.setMaxWidth(960);
        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add(atlantafx.base.theme.Tweaks.EDGE_TO_EDGE);
        return scroll;
    }

    /** Nach einer Änderung: geändert markieren; bei neuen oder entfernten Zeilen alles neu aufbauen. */
    private void changed() {
        dirty.set(true);
        detail.set(tr("%d Farben", editor.colorCount()));
    }

    private void load() {
        loadedStamp = FileStamps.of(workspace.colorsFile());
        try {
            editor.setValue(new ConfigLoader().loadColors(workspace.colorsFile()));
            hideBanner();
        } catch (ConfigException e) {
            editor.setValue(ColorConfig.EMPTY);
            showBanner(tr("farben.json fehlerhaft: %s", String.join("; ", e.problems())), Styles.DANGER);
        }
        dirty.set(false);
        detail.set(tr("%d Farben", editor.colorCount()));
    }

    @Override
    public boolean save() {
        if (!dirty.get()) {
            return false;
        }
        ColorConfig config = editor.value();
        List<String> problems = new ArrayList<>(config.problems());
        if (editor.hasUnnamed()) {
            problems.add(tr("Eine Farbe hat keinen Namen."));
        }
        if (!problems.isEmpty()) {
            showBanner(tr("Nicht gespeichert:\n%s", problems.stream().map(p -> "• " + p)
                    .collect(Collectors.joining("\n"))), Styles.DANGER);
            return false;
        }
        if (FileStamps.changedSince(workspace.colorsFile(), loadedStamp)
                && !FileStamps.confirmOverwrite(dialogs, tr("Die Datei farben.json"))) {
            return false;
        }
        try {
            workspace.saveColors(config);
            loadedStamp = FileStamps.of(workspace.colorsFile());
            dirty.set(false);
            hideBanner();
            toasts.success(tr("Gespeichert."));
            return true;
        } catch (IOException e) {
            showBanner(tr("Speichern fehlgeschlagen: %s", e.getMessage()), Styles.DANGER);
            return false;
        }
    }

    private void showBanner(String text, String style) {
        banner.setText(text);
        banner.getStyleClass().setAll("label", "result-banner", style.equals(Styles.SUCCESS) ? "banner-success"
                : "banner-danger");
        banner.setVisible(true);
        banner.setManaged(true);
    }

    private void hideBanner() {
        banner.setVisible(false);
        banner.setManaged(false);
    }
}
