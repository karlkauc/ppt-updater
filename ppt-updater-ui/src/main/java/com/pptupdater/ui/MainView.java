package com.pptupdater.ui;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.secret.PasswordResolver;
import com.pptupdater.core.workspace.Workspace;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javafx.beans.property.BooleanProperty;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.feather.Feather;

/**
 * Main window in the style of Office: ribbon at the top, content of the chosen page, status bar at the bottom.
 *
 * <ul>
 *   <li><b>Home</b> (business users): choose a presentation, set parameters, start the run, check the report</li>
 *   <li><b>Presentations</b> and <b>Data sources</b> (power users): setup</li>
 *   <li><b>View</b> and <b>Help</b>: theme, ribbon, documentation</li>
 * </ul>
 */
final class MainView extends BorderPane {

    enum Page {
        RUN, PRESENTATIONS, DATASOURCES, COLORS, LIBRARY;

        /** Label of the tab in the language of the user interface. */
        String label() {
            return switch (this) {
                case RUN -> tr("Start");
                case PRESENTATIONS -> tr("Präsentationen");
                case DATASOURCES -> tr("Datenquellen");
                case COLORS -> tr("Farben");
                case LIBRARY -> tr("Bibliothek");
            };
        }

        String tabId() {
            return "nav-" + name().toLowerCase();
        }
    }

    static final String VIEW_TAB = "ribbon-view";
    static final String HELP_TAB = "ribbon-help";

    private final Workspace workspace;
    private final Map<Page, Supplier<Node>> pages = new LinkedHashMap<>();
    private final Map<Page, Node> created = new LinkedHashMap<>();
    private final Toasts toasts = new Toasts();
    private final AppSettings settings;
    private final FileOpener opener;
    private final Ribbon ribbon = new Ribbon();
    private final KeyTips keyTips = new KeyTips(ribbon);
    private final StatusBar statusBar;
    private final Consumer<Backstage.Section> backstage;
    private final ListChangeListener<Ribbon.Tab> contextualListener = c -> updateContextualTabs();
    private ObservableList<Ribbon.Tab> contextual;
    private Page current = Page.RUN;

    MainView(Workspace workspace, AppSettings settings, FileOpener opener, Executor executor, Dialogs dialogs,
             PasswordResolver passwords, ThemeManager theme, BooleanProperty ribbonCollapsed,
             Consumer<Backstage.Section> backstage, Consumer<com.pptupdater.core.i18n.I18n.Language> language) {
        this.workspace = workspace;
        this.settings = settings;
        this.opener = opener;
        this.backstage = backstage;
        getStyleClass().add("main-view");

        pages.put(Page.RUN, () -> new RunView(workspace, settings, opener, executor, dialogs, passwords,
                () -> show(Page.PRESENTATIONS), toasts));
        Supplier<java.util.Optional<com.pptupdater.core.config.DataSourcesConfig>> unsavedSources =
                () -> created.get(Page.DATASOURCES) instanceof DataSourcesView d ? d.unsavedConfig()
                        : java.util.Optional.empty();
        pages.put(Page.PRESENTATIONS, () -> {
            PresentationsView view = new PresentationsView(workspace, settings, dialogs, executor, passwords, toasts,
                    unsavedSources);
            view.setOnOpenLibrary(this::openInLibrary);
            return view;
        });
        pages.put(Page.DATASOURCES, () -> new DataSourcesView(workspace, dialogs, executor, passwords, toasts));
        pages.put(Page.COLORS, () -> new ColorsView(workspace, dialogs, toasts));
        pages.put(Page.LIBRARY, () -> new LibraryView(workspace, settings, dialogs, executor, passwords, toasts,
                opener, unsavedSources, this::openUsage));

        String name = workspace.root().getFileName() != null ? workspace.root().getFileName().toString()
                : workspace.root().toString();
        ribbon.setTitle(name + " – PPT Updater");
        ribbon.fileButton().setOnAction(e -> backstage.accept(Backstage.Section.HOME));
        for (Page page : Page.values()) {
            ribbon.addTab(new Ribbon.Tab(page.tabId(), page.label(), () -> created.get(page) instanceof RibbonPage p
                    ? p.ribbonGroups() : List.of()));
        }
        ribbon.addTab(new Ribbon.Tab(VIEW_TAB, tr("Ansicht"), viewGroups(theme, ribbonCollapsed)));
        ribbon.addTab(new Ribbon.Tab(HELP_TAB, tr("Hilfe"), helpGroups()));
        ribbon.setOnTab(id -> {
            for (Page page : Page.values()) {
                if (page.tabId().equals(id)) {
                    display(page);
                }
            }
            ribbon.select(id);
        });
        ribbon.collapsedProperty().bindBidirectional(ribbonCollapsed);
        quickAccess();

        statusBar = new StatusBar(name, workspace.root().toString(), () -> backstage.accept(Backstage.Section.OPEN),
                settings.language(), language);
        setTop(ribbon);
        setBottom(statusBar);
        show(Page.RUN);
        sceneProperty().addListener((o, old, scene) -> {
            if (old != null) {
                keyTips.uninstall(old);
            }
            if (scene != null) {
                installShortcuts(scene);
                keyTips.install(scene);
            }
        });
    }

    Workspace workspace() {
        return workspace;
    }

    Ribbon ribbon() {
        return ribbon;
    }

    KeyTips keyTips() {
        return keyTips;
    }

    StatusBar statusBar() {
        return statusBar;
    }

    // --- Ribbon -------------------------------------------------------------------------------

    /** Quick Access Toolbar: save, create, refresh – act on the current page. */
    private void quickAccess() {
        ribbon.quickAccess().getChildren().addAll(
                qat("qat-save", Feather.SAVE, tr("Speichern"), tr("Strg+S"), this::save),
                qat("qat-run", Feather.PLAY, tr("Präsentation erzeugen"), tr("Strg+Enter"), this::runCurrent),
                qat("qat-refresh", Feather.REFRESH_CW, tr("Aktualisieren"), "F5", this::refreshCurrent));
    }

    private static Button qat(String id, Ikon icon, String title, String shortcut, Runnable action) {
        Button button = new Button(null, Icons.of(icon));
        button.setId(id);
        button.getStyleClass().setAll("button", "qat-button");
        button.setFocusTraversable(false);
        button.setOnAction(e -> action.run());
        RibbonGroup.tip(button, title, shortcut, null);
        return button;
    }

    private Supplier<List<RibbonGroup>> viewGroups(ThemeManager theme, BooleanProperty ribbonCollapsed) {
        ToggleGroup themes = new ToggleGroup();
        VBox modes = RibbonGroup.stack();
        for (ThemeManager.Mode mode : ThemeManager.Mode.values()) {
            ToggleButton button = RibbonGroup.small(new ToggleButton(), mode.label(), switch (mode) {
                case SYSTEM -> Feather.MONITOR;
                case LIGHT -> Feather.SUN;
                case DARK -> Feather.MOON;
            });
            button.setId("view-theme-" + mode.name().toLowerCase());
            button.setToggleGroup(themes);
            button.setSelected(theme.modeProperty().get() == mode);
            button.setOnAction(e -> {
                button.setSelected(true);
                theme.modeProperty().set(mode);
            });
            modes.getChildren().add(button);
        }
        theme.modeProperty().addListener((o, a, mode) -> themes.getToggles().forEach(t -> t.setSelected(
                ((ToggleButton) t).getId().equals("view-theme-" + mode.name().toLowerCase()))));
        RibbonGroup design = new RibbonGroup(tr("Design"), modes);

        ToggleButton collapse = RibbonGroup.large(new ToggleButton(), tr("Menüband reduzieren"), Feather.CHEVRONS_UP);
        collapse.setId("view-collapse");
        collapse.selectedProperty().bindBidirectional(ribbonCollapsed);
        RibbonGroup.tip(collapse, tr("Menüband reduzieren"), tr("Strg+F1"), tr("Nur die Registerkarten anzeigen;"
                + " ein Klick auf eine Registerkarte klappt das Menüband vorübergehend auf."));
        RibbonGroup band = new RibbonGroup(tr("Menüband"), collapse);

        Button pagesRun = RibbonGroup.small("view-run", tr("Start"), Feather.PLAY, () -> show(Page.RUN));
        Button pagesPres = RibbonGroup.small("view-presentations", tr("Präsentationen"), Feather.FILE_TEXT,
                () -> show(Page.PRESENTATIONS));
        Button pagesDs = RibbonGroup.small("view-datasources", tr("Datenquellen"), Feather.DATABASE,
                () -> show(Page.DATASOURCES));
        RibbonGroup.tip(pagesRun, tr("Start"), tr("Strg+1"), tr("Präsentationen erzeugen."));
        RibbonGroup.tip(pagesPres, tr("Präsentationen"), tr("Strg+2"), tr("Vorlagen und Bindings einrichten."));
        RibbonGroup.tip(pagesDs, tr("Datenquellen"), tr("Strg+3"), tr("Datenbankverbindungen einrichten."));
        Button pagesColors = RibbonGroup.small("view-colors", tr("Farben"), Feather.DROPLET, () -> show(Page.COLORS));
        RibbonGroup.tip(pagesColors, tr("Farben"), tr("Strg+4"), tr("CI-Farben für Charts und Tabellen pflegen."));
        Button pagesLibrary = RibbonGroup.small("view-library", tr("Bibliothek"), Feather.BOOK,
                () -> show(Page.LIBRARY));
        RibbonGroup.tip(pagesLibrary, tr("Bibliothek"), tr("Strg+5"),
                tr("Wiederverwendbare SQL-Abfragen für alle Präsentationen pflegen."));
        RibbonGroup nav = new RibbonGroup(tr("Seiten"), RibbonGroup.stack(pagesRun, pagesPres, pagesDs),
                RibbonGroup.stack(pagesColors, pagesLibrary));
        List<RibbonGroup> groups = List.of(design, band, nav);
        return () -> groups;
    }

    private Supplier<List<RibbonGroup>> helpGroups() {
        Button help = RibbonGroup.large("help-docs", tr("Hilfe"), Feather.HELP_CIRCLE,
                () -> Help.documentation().ifPresent(opener::open));
        help.setDisable(Help.documentation().isEmpty());
        RibbonGroup.tip(help, tr("Hilfe"), "F1", tr("Dokumentation im Browser öffnen."));
        Button it = RibbonGroup.large("help-it", tr("IT-Handbuch"), Feather.SHIELD,
                () -> Help.itDocumentation().ifPresent(opener::open));
        it.setDisable(Help.itDocumentation().isEmpty());
        RibbonGroup.tip(it, tr("IT-Handbuch"), null, tr("Datenflüsse, Sicherheitskonzept, Betrieb und Testnachweis"
                + " für die IT im Browser öffnen."));
        Button info = RibbonGroup.large("showInfo", tr("Info"), Feather.INFO,
                () -> backstage.accept(Backstage.Section.INFO));
        RibbonGroup.tip(info, tr("Info"), null, tr("Version, Arbeitsverzeichnis und Log-Datei."));
        Button log = RibbonGroup.large("help-log", tr("Log-Ordner"), Feather.FILE_TEXT,
                () -> opener.open(Launcher.logFile().getParent()));
        RibbonGroup.tip(log, tr("Log-Ordner öffnen"), null, tr("Ordner mit der Log-Datei im Explorer öffnen, z. B. für"
                + " den Support."));
        List<RibbonGroup> groups = List.of(new RibbonGroup(tr("Hilfe"), help, it, info),
                new RibbonGroup(tr("Support"), log));
        return () -> groups;
    }

    // --- Pages --------------------------------------------------------------------------------

    /** true if a page has unsaved changes. */
    boolean hasUnsavedChanges() {
        return created.values().stream().anyMatch(n -> n instanceof UnsavedChanges u && u.isDirty());
    }

    /** What is unsaved, for the question ("Presentation "X", data sources"). */
    String unsavedDescription() {
        List<String> parts = new java.util.ArrayList<>();
        created.values().forEach(n -> {
            if (n instanceof UnsavedChanges u && u.isDirty()) {
                parts.add(u.unsavedLabel());
            }
        });
        return String.join(", ", parts);
    }

    /** Save all pages with unsaved changes; false if something could not be saved. */
    boolean saveAll() {
        boolean ok = true;
        for (Map.Entry<Page, Node> e : created.entrySet()) {
            boolean dirty = e.getValue() instanceof UnsavedChanges u && u.isDirty();
            if (dirty && e.getValue() instanceof PageActions a && !a.save()) {
                show(e.getKey());
                ok = false;
            }
        }
        return ok;
    }

    void show(Page page) {
        display(page);
        ribbon.select(page.tabId());
    }

    Page current() {
        return current;
    }

    /** true while a run is running on the page "Create". */
    boolean isRunning() {
        return created.get(Page.RUN) instanceof RunView run && run.isRunning();
    }

    /** Pages are created once; when shown again they reload their data. */
    private void display(Page page) {
        current = page;
        Node existing = created.get(page);
        if (existing == null) {
            existing = pages.get(page).get();
            created.put(page, existing);
            rememberDivider(page, existing);
        } else if (existing instanceof Refreshable r) {
            r.refresh();
        }
        setCenter(existing);
        ribbon.setFallback(page.tabId());
        if (contextual != null) {
            contextual.removeListener(contextualListener);
            contextual = null;
        }
        if (existing instanceof RibbonPage p) {
            contextual = p.contextualTabs();
            contextual.addListener(contextualListener);
            statusBar.bind(p.status(), p.detail());
        }
        updateContextualTabs();
    }

    private void updateContextualTabs() {
        ribbon.setContextualTabs(contextual == null ? List.of() : List.copyOf(contextual));
    }

    /** Remember the width of the list column per page. */
    private void rememberDivider(Page page, Node node) {
        if (node instanceof javafx.scene.control.SplitPane split && !split.getDividers().isEmpty()) {
            String key = page.name().toLowerCase();
            split.setDividerPositions(settings.divider(key, split.getDividerPositions()[0]));
            split.getDividers().getFirst().positionProperty().addListener((o, a, pos) ->
                    settings.setDivider(key, pos.doubleValue()));
        }
    }

    Toasts toasts() {
        return toasts;
    }

    /** "Open in library" in the query editor: page Library with the query. */
    void openInLibrary(String ref) {
        show(Page.LIBRARY);
        if (created.get(Page.LIBRARY) instanceof LibraryView library) {
            library.select(ref);
        }
    }

    /** Usage of a library query: open the presentation, at the binding or in the tab General. */
    void openUsage(com.pptupdater.core.workspace.Workspace.LibraryUsage usage) {
        show(Page.PRESENTATIONS);
        if (created.get(Page.PRESENTATIONS) instanceof PresentationsView presentations) {
            presentations.openAt(usage.presentationId(), usage.shape());
        }
    }

    private void save() {
        if (created.get(current) instanceof PageActions a) {
            a.save();
        }
    }

    private void runCurrent() {
        if (current != Page.RUN) {
            show(Page.RUN);
        }
        if (created.get(current) instanceof PageActions a) {
            a.run();
        }
    }

    private void refreshCurrent() {
        if (created.get(current) instanceof Refreshable r) {
            r.refresh();
        }
    }

    /**
     * Keyboard shortcuts as in Office: Ctrl+1 to Ctrl+5 pages, Ctrl+S save, Ctrl+Enter create, F5 refresh,
     * F1 help, Ctrl+F1 collapse the ribbon, Ctrl+O open, Ctrl+N new, Ctrl+D duplicate, Ctrl+F filter bindings,
     * F2 rename (Del deletes in the lists, see the pages).
     */
    private void installShortcuts(javafx.scene.Scene scene) {
        var accelerators = scene.getAccelerators();
        accelerators.put(KeyCombination.keyCombination("Shortcut+1"), () -> show(Page.RUN));
        accelerators.put(KeyCombination.keyCombination("Shortcut+2"), () -> show(Page.PRESENTATIONS));
        accelerators.put(KeyCombination.keyCombination("Shortcut+3"), () -> show(Page.DATASOURCES));
        accelerators.put(KeyCombination.keyCombination("Shortcut+4"), () -> show(Page.COLORS));
        accelerators.put(KeyCombination.keyCombination("Shortcut+5"), () -> show(Page.LIBRARY));
        accelerators.put(KeyCombination.keyCombination("Shortcut+S"), this::save);
        // Ctrl+Enter: the page decides (Home: create, bindings: test query); otherwise like "Create"
        accelerators.put(KeyCombination.keyCombination("Shortcut+Enter"), () -> {
            if (!(created.get(current) instanceof PageActions a && a.run())) {
                runCurrent();
            }
        });
        accelerators.put(KeyCombination.keyCombination("F5"), this::refreshCurrent);
        // text fields handle Ctrl+Z themselves; it only arrives here when no text field has the focus
        accelerators.put(KeyCombination.keyCombination("Shortcut+Z"), () -> {
            if (created.get(current) instanceof PageActions a) {
                a.undo();
            }
        });
        accelerators.put(KeyCombination.keyCombination("Shortcut+Y"), () -> {
            if (created.get(current) instanceof PageActions a) {
                a.redo();
            }
        });
        // F1: help for the section of the current page
        accelerators.put(KeyCombination.keyCombination("F1"), () -> Help.uiDocumentation()
                .ifPresent(doc -> opener.openAt(doc, Help.anchor(current, doc))));
        accelerators.put(KeyCombination.keyCombination("Shortcut+F1"),
                () -> ribbon.collapsedProperty().set(!ribbon.collapsedProperty().get()));
        accelerators.put(KeyCombination.keyCombination("Shortcut+O"), () -> backstage.accept(Backstage.Section.OPEN));
        accelerators.put(KeyCombination.keyCombination("Shortcut+N"), () -> {
            // on "Home", Ctrl+N creates a new presentation (like File → New)
            if (current == Page.RUN) {
                show(Page.PRESENTATIONS);
            }
            if (created.get(current) instanceof PageActions a) {
                a.createNew();
            }
        });
        accelerators.put(KeyCombination.keyCombination("Shortcut+D"), () -> {
            if (created.get(current) instanceof PageActions a) {
                a.duplicateSelected();
            }
        });
        // Ctrl+F: Presentations → filter bindings
        accelerators.put(KeyCombination.keyCombination("Shortcut+F"), () -> {
            if (created.get(current) instanceof PageActions a) {
                a.find();
            }
        });
        accelerators.put(KeyCombination.keyCombination("F2"), () -> {
            if (created.get(current) instanceof PageActions a) {
                a.rename();
            }
        });
    }
}
