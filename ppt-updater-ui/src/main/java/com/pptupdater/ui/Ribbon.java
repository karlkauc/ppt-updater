package com.pptupdater.ui;

import static com.pptupdater.core.i18n.I18n.tr;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.event.ActionEvent;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Separator;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.feather.Feather;

/**
 * Office-style ribbon: title bar with quick access, a row with "File" and the tabs, below that the
 * groups of the selected tab. Contextual tabs (e.g. "Binding Tools") appear highlighted in color
 * after the others. The ribbon can be collapsed (Ctrl+F1, double-click on a
 * tab); then it only opens temporarily when a tab is clicked.
 */
final class Ribbon extends VBox {

    /** Tab: identifier (= ID of the button), label and its groups (queried when selected). */
    record Tab(String id, String text, Supplier<List<RibbonGroup>> groups) {
    }

    private final HBox quickAccess = new HBox(2);
    private final Label title = new Label();
    private final Button fileButton = new Button(tr("Datei"));
    private final HBox regularTabs = new HBox(0);
    private final HBox contextualTabs = new HBox(0);
    private final HBox body = new HBox();
    private final ToggleGroup group = new ToggleGroup();
    private final Map<String, ToggleButton> buttons = new LinkedHashMap<>();
    private final Map<String, Tab> tabs = new LinkedHashMap<>();
    private final BooleanProperty collapsed = new SimpleBooleanProperty(false);
    private final BooleanProperty open = new SimpleBooleanProperty(false);
    private final ReadOnlyStringWrapper selected = new ReadOnlyStringWrapper();
    private final Button collapseButton = new Button();
    private Consumer<String> onTab = this::select;
    private String fallback;

    Ribbon() {
        getStyleClass().add("ribbon");

        // title bar in accent color: logo, quick access, title
        quickAccess.getStyleClass().add("quick-access");
        quickAccess.setAlignment(Pos.CENTER_LEFT);
        title.getStyleClass().add("ribbon-title");
        title.setId("ribbonTitle");
        Region left = new Region();
        Region right = new Region();
        HBox.setHgrow(left, Priority.ALWAYS);
        HBox.setHgrow(right, Priority.ALWAYS);
        HBox titleBar = new HBox(6, Branding.logo(18), quickAccess, left, title, right);
        titleBar.getStyleClass().add("ribbon-titlebar");
        titleBar.setAlignment(Pos.CENTER_LEFT);

        fileButton.setId("fileButton");
        fileButton.getStyleClass().setAll("button", "ribbon-file");
        fileButton.setFocusTraversable(false);
        RibbonGroup.tip(fileButton, tr("Datei"), "Alt+D",
                tr("Arbeitsverzeichnis öffnen oder schließen, Info und Optionen."));

        contextualTabs.getStyleClass().add("ribbon-contextual");
        contextualTabs.setAlignment(Pos.BOTTOM_LEFT);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        collapseButton.setId("ribbonCollapse");
        collapseButton.getStyleClass().setAll("button", "ribbon-collapse");
        collapseButton.setFocusTraversable(false);
        collapseButton.setOnAction(e -> collapsed.set(!collapsed.get()));
        HBox tabRow = new HBox(0, fileButton, regularTabs, contextualTabs, spacer, collapseButton);
        tabRow.getStyleClass().add("ribbon-tabs");
        tabRow.setAlignment(Pos.BOTTOM_LEFT);

        body.getStyleClass().add("ribbon-body");
        body.setId("ribbonBody");
        VBox.setMargin(body, new javafx.geometry.Insets(0, 6, 0, 6));
        // after a command a collapsed ribbon closes again
        body.addEventHandler(ActionEvent.ACTION, e -> open.set(false));
        body.visibleProperty().bind(collapsed.not().or(open));
        body.managedProperty().bind(body.visibleProperty());

        collapsed.addListener((o, a, c) -> {
            open.set(false);
            updateCollapseButton();
        });
        updateCollapseButton();
        getChildren().addAll(titleBar, tabRow, body);

        // a click outside closes a temporarily opened ribbon
        sceneProperty().addListener((o, old, scene) -> {
            if (scene != null) {
                scene.addEventFilter(MouseEvent.MOUSE_PRESSED, this::closeOnOutsideClick);
            }
            if (old != null) {
                old.removeEventFilter(MouseEvent.MOUSE_PRESSED, this::closeOnOutsideClick);
            }
        });
    }

    private void closeOnOutsideClick(MouseEvent e) {
        if (open.get() && e.getTarget() instanceof Node target && !isInside(target)) {
            open.set(false);
        }
    }

    private boolean isInside(Node node) {
        for (Node n = node; n != null; n = n.getParent()) {
            if (n == this) {
                return true;
            }
        }
        return false;
    }

    private void updateCollapseButton() {
        collapseButton.setGraphic(Icons.of(collapsed.get() ? Feather.CHEVRON_DOWN : Feather.CHEVRON_UP));
        RibbonGroup.tip(collapseButton, collapsed.get() ? tr("Menüband anheften") : tr("Menüband reduzieren"),
                tr("Strg+F1"), collapsed.get() ? tr("Menüband immer anzeigen.")
                        : tr("Nur die Registerkarten anzeigen, um Platz zu sparen."));
    }

    /** Buttons of the quick access toolbar in the title bar. */
    HBox quickAccess() {
        return quickAccess;
    }

    Button fileButton() {
        return fileButton;
    }

    void setTitle(String text) {
        title.setText(text);
    }

    BooleanProperty collapsedProperty() {
        return collapsed;
    }

    /** true while a collapsed ribbon is temporarily open. */
    boolean isTemporarilyOpen() {
        return open.get();
    }

    ReadOnlyStringProperty selectedProperty() {
        return selected.getReadOnlyProperty();
    }

    /** What happens when a tab is clicked (default: just select it). */
    void setOnTab(Consumer<String> handler) {
        this.onTab = handler;
    }

    /** Tab that is selected when a selected contextual tab disappears. */
    void setFallback(String id) {
        this.fallback = id;
    }

    /** Add a normal tab. */
    ToggleButton addTab(Tab tab) {
        ToggleButton button = tabButton(tab);
        regularTabs.getChildren().add(button);
        return button;
    }

    /** Set the contextual tabs (empty: none), e.g. "Binding Tools". */
    void setContextualTabs(List<Tab> list) {
        List<String> old = new ArrayList<>();
        contextualTabs.getChildren().forEach(n -> old.add(n.getId()));
        for (String id : old) {
            if (id != null && buttons.containsKey(id)) {
                buttons.remove(id).setToggleGroup(null);
                tabs.remove(id);
            }
        }
        contextualTabs.getChildren().clear();
        for (Tab tab : list) {
            ToggleButton button = tabButton(tab);
            button.getStyleClass().add("contextual");
            contextualTabs.getChildren().add(button);
        }
        contextualTabs.setVisible(!list.isEmpty());
        contextualTabs.setManaged(!list.isEmpty());
        if (selected.get() != null && !tabs.containsKey(selected.get()) && fallback != null) {
            select(fallback);
        }
    }

    private ToggleButton tabButton(Tab tab) {
        ToggleButton button = new ToggleButton(tab.text());
        button.setId(tab.id());
        button.getStyleClass().setAll("ribbon-tab");
        button.setToggleGroup(group);
        button.setFocusTraversable(false);
        button.setMnemonicParsing(false);
        button.setOnAction(e -> {
            button.setSelected(true);
            if (collapsed.get()) {
                open.set(!open.get() || !tab.id().equals(selected.get()));
            }
            onTab.accept(tab.id());
        });
        button.addEventHandler(MouseEvent.MOUSE_CLICKED, e -> {
            if (e.getButton() == MouseButton.PRIMARY && e.getClickCount() == 2) {
                collapsed.set(!collapsed.get());
            }
        });
        buttons.put(tab.id(), button);
        tabs.put(tab.id(), tab);
        return button;
    }

    /** Select a tab and show its groups. */
    void select(String id) {
        Tab tab = tabs.get(id);
        if (tab == null) {
            return;
        }
        buttons.get(id).setSelected(true);
        selected.set(id);
        refresh();
    }

    /** Query the groups of the selected tab again (e.g. after a page was created). */
    void refresh() {
        Tab tab = tabs.get(selected.get());
        body.getChildren().clear();
        if (tab == null) {
            return;
        }
        List<RibbonGroup> groups = tab.groups().get();
        for (int i = 0; i < groups.size(); i++) {
            if (i > 0) {
                Separator separator = new Separator(Orientation.VERTICAL);
                separator.getStyleClass().add("ribbon-separator");
                body.getChildren().add(separator);
            }
            body.getChildren().add(groups.get(i));
        }
    }

    /** Groups currently shown. */
    List<RibbonGroup> visibleGroups() {
        return body.getChildren().stream().filter(RibbonGroup.class::isInstance).map(RibbonGroup.class::cast)
                .toList();
    }

    /** Button of a tab. */
    ToggleButton tabButton(String id) {
        return buttons.get(id);
    }

    /** All tabs in display order (for KeyTips). */
    List<ToggleButton> tabButtons() {
        List<ToggleButton> all = new ArrayList<>();
        regularTabs.getChildren().forEach(n -> all.add((ToggleButton) n));
        contextualTabs.getChildren().forEach(n -> all.add((ToggleButton) n));
        return all;
    }
}
