package com.pptupdater.ui;

import static com.pptupdater.core.i18n.I18n.tr;

import atlantafx.base.theme.Styles;
import atlantafx.base.theme.Tweaks;
import com.pptupdater.core.config.ConfigException;
import com.pptupdater.core.config.ConfigLoader;
import com.pptupdater.core.config.DataSourcesConfig;
import com.pptupdater.core.config.ParameterType;
import com.pptupdater.core.data.Connectors;
import com.pptupdater.core.data.DataSourceConnector;
import com.pptupdater.core.data.DataSources;
import com.pptupdater.core.data.QueryResult;
import com.pptupdater.core.data.TableInfo;
import com.pptupdater.core.format.ValueFormatter;
import com.pptupdater.core.library.LibrariesConfig;
import com.pptupdater.core.library.LibraryColumn;
import com.pptupdater.core.library.LibraryParameter;
import com.pptupdater.core.library.LibraryQuery;
import com.pptupdater.core.library.LibraryQueryParser;
import com.pptupdater.core.library.LocalizedText;
import com.pptupdater.core.library.QueryArguments;
import com.pptupdater.core.library.QueryLibrary;
import com.pptupdater.core.secret.PasswordResolver;
import com.pptupdater.core.sql.NamedParameterSql;
import com.pptupdater.core.workspace.Workspace;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.feather.Feather;

/**
 * Seite „Bibliothek“: Abfragen der Abfrage-Bibliotheken ansehen, bearbeiten, testen, anlegen, duplizieren,
 * umbenennen (mit den Verweisen in allen Präsentationen) und löschen; dazu die Liste der Bibliotheken
 * ({@code libraries.json}). Jede Abfrage ist eine eigene {@code .sql}-Datei und wird einzeln gespeichert.
 */
final class LibraryView extends SplitPane implements Refreshable, PageActions, RibbonPage, UnsavedChanges {

    private static final int PREVIEW_ROWS = 50;

    /** Knoten im Baum: Bibliothek ({@code folder} und {@code query} leer), Ordner oder Abfrage. */
    record Item(QueryLibrary.Library library, String folder, LibraryQuery query) {

        /** Ordner, in dem eine neue Abfrage vorgeschlagen wird. */
        String folderForNew() {
            if (query != null) {
                int slash = query.id().lastIndexOf('/');
                return slash < 0 ? "" : query.id().substring(0, slash);
            }
            return folder == null ? "" : folder;
        }
    }

    /** Eingabefelder eines Parameters. */
    private record ParamRow(ComboBox<ParameterType> type, TextField defaultValue, TextField de, TextField en) {
    }

    /** Eingabefelder einer Ergebnisspalte. */
    private record ColumnRow(TextField name, ComboBox<ParameterType> type, TextField de, TextField en) {
    }

    private final Workspace workspace;
    private final AppSettings settings;
    private final Dialogs dialogs;
    private final Executor executor;
    private final PasswordResolver passwords;
    private final Toasts toasts;
    private final FileOpener opener;
    private final Supplier<Optional<DataSourcesConfig>> unsavedDataSources;
    private final Consumer<Workspace.LibraryUsage> openUsage;

    private QueryLibrary library = QueryLibrary.EMPTY;
    private String libraryError;
    /** Gespeicherter Stand der gezeigten Abfrage (bei {@link #currentIsNew} der noch nicht gespeicherte Entwurf). */
    private LibraryQuery current;
    private boolean currentIsNew;
    private FileTime loadedStamp;
    private boolean updating;
    private boolean switching;
    private final BooleanProperty dirty = new SimpleBooleanProperty(false);
    private final BooleanProperty readOnly = new SimpleBooleanProperty(false);
    private final BooleanProperty hasCurrent = new SimpleBooleanProperty(false);
    private final StringProperty detail = new SimpleStringProperty("");

    // Liste
    private final TextField search = new TextField();
    private final TreeView<Item> tree = new TreeView<>();
    private final Label listProblems = new Label();

    // Formular
    private final Label title = new Label();
    private final Label subtitle = new Label();
    private final Label banner = new Label();
    private final Label readOnlyHint = new Label();
    private final TextField titleDe = new TextField();
    private final TextField titleEn = new TextField();
    private final TextArea descDe = new TextArea();
    private final TextArea descEn = new TextArea();
    private final ComboBox<String> source = new ComboBox<>();
    private final TextField tags = new TextField();
    private final SqlEditor sql = new SqlEditor();
    private final GridPane paramsGrid = new GridPane();
    private final Label paramsHint = new Label();
    private final Map<String, ParamRow> paramRows = new LinkedHashMap<>();
    private final List<String> paramOrder = new ArrayList<>();
    private final GridPane columnsGrid = new GridPane();
    private final List<ColumnRow> columnRows = new ArrayList<>();
    private final Button addColumn = new Button(tr("Spalte hinzufügen"), Icons.of(Feather.PLUS));
    private final Button adoptColumns = new Button(tr("Spalten aus dem Testergebnis"), Icons.of(Feather.DOWNLOAD));
    private final GridPane testGrid = new GridPane();
    private final Map<String, TextField> testInputs = new LinkedHashMap<>();
    private final Button testButton = new Button(tr("Abfrage testen"), Icons.of(Feather.PLAY));
    private final Label previewInfo = new Label();
    private final TableView<List<Object>> preview = new TableView<>();
    private QueryResult lastResult;
    private final ListView<Workspace.LibraryUsage> usages = new ListView<>();
    private final VBox form = new VBox(16);
    private final VBox empty = new VBox();
    private final SchemaCache schema;

    // Menüband
    private final Button newButton = new Button();
    private final Button duplicateButton = new Button();
    private final Button renameButton = new Button();
    private final Button deleteButton = new Button();
    private final Button saveButton = new Button();
    private final Button discardButton = new Button();
    private final Button testRibbonButton = new Button();
    private final Button manageButton = new Button();
    private final Button folderButton = new Button();
    private final List<RibbonGroup> ribbonGroups;

    LibraryView(Workspace workspace, AppSettings settings, Dialogs dialogs, Executor executor,
                PasswordResolver passwords, Toasts toasts, FileOpener opener,
                Supplier<Optional<DataSourcesConfig>> unsavedDataSources,
                Consumer<Workspace.LibraryUsage> openUsage) {
        this.workspace = workspace;
        this.settings = settings;
        this.dialogs = dialogs;
        this.executor = executor;
        this.passwords = passwords;
        this.toasts = toasts;
        this.opener = opener;
        this.unsavedDataSources = unsavedDataSources;
        this.openUsage = openUsage;
        this.schema = new SchemaCache(this::prepareTables, executor);
        getStyleClass().add("library-view");
        getItems().addAll(buildList(), buildDetail());
        setDividerPositions(0.34);
        ribbonGroups = buildRibbon();
        loadLibrary();
        rebuildTree(null);
        show(null, false);
    }

    // --- Menüband, Statusleiste, Tastenkürzel --------------------------------------------------

    private List<RibbonGroup> buildRibbon() {
        RibbonGroup.large(newButton, tr("Neue Abfrage"), Feather.PLUS_CIRCLE);
        newButton.setId("newLibraryQuery");
        newButton.setOnAction(e -> create());
        RibbonGroup.tip(newButton, tr("Neue Abfrage"), tr("Strg+N"),
                tr("Abfrage in der gewählten Bibliothek und im gewählten Ordner anlegen."));
        RibbonGroup.small(duplicateButton, tr("Duplizieren"), Feather.COPY);
        duplicateButton.setId("duplicateLibraryQuery");
        duplicateButton.disableProperty().bind(hasCurrent.not());
        duplicateButton.setOnAction(e -> duplicate());
        RibbonGroup.tip(duplicateButton, tr("Duplizieren"), tr("Strg+D"), tr("Kopie der Abfrage anlegen, auch aus "
                + "einer schreibgeschützten Bibliothek in eine eigene."));
        RibbonGroup.small(renameButton, tr("Umbenennen"), Feather.EDIT_3);
        renameButton.setId("renameLibraryQuery");
        renameButton.disableProperty().bind(hasCurrent.not().or(readOnly));
        renameButton.setOnAction(e -> rename());
        RibbonGroup.tip(renameButton, tr("Umbenennen"), "F2", tr("ID ändern oder in einen anderen Ordner verschieben;"
                + " Präsentationen, die die Abfrage verwenden, werden angepasst."));
        RibbonGroup.small(deleteButton, tr("Löschen"), Feather.TRASH_2);
        deleteButton.setId("deleteLibraryQuery");
        deleteButton.disableProperty().bind(hasCurrent.not().or(readOnly));
        deleteButton.setOnAction(e -> delete());
        RibbonGroup.tip(deleteButton, tr("Löschen"), tr("Entf"),
                tr("Abfrage löschen; nicht möglich, solange eine Präsentation sie verwendet."));

        RibbonGroup.large(saveButton, tr("Speichern"), Feather.SAVE);
        saveButton.getStyleClass().add("primary");
        saveButton.setId("saveLibraryQuery");
        saveButton.disableProperty().bind(dirty.not());
        saveButton.setOnAction(e -> save());
        RibbonGroup.tip(saveButton, tr("Speichern"), tr("Strg+S"), tr("Abfrage in ihre .sql-Datei speichern."));
        RibbonGroup.small(discardButton, tr("Verwerfen"), Feather.ROTATE_CCW);
        discardButton.setId("discardLibraryQuery");
        discardButton.disableProperty().bind(dirty.not());
        discardButton.setOnAction(e -> discard());
        RibbonGroup.tip(discardButton, tr("Änderungen verwerfen"), null,
                tr("Zum zuletzt gespeicherten Stand zurückkehren."));

        RibbonGroup.large(testRibbonButton, tr("Abfrage testen"), Feather.PLAY);
        testRibbonButton.setId("ribbonTestLibraryQuery");
        testRibbonButton.disableProperty().bind(hasCurrent.not());
        testRibbonButton.setOnAction(e -> test());
        RibbonGroup.tip(testRibbonButton, tr("Abfrage testen"), tr("Strg+Enter"),
                tr("Abfrage mit den Testwerten ausführen und die ersten Zeilen zeigen."));

        RibbonGroup.large(manageButton, tr("Bibliotheken verwalten"), Feather.LAYERS);
        manageButton.setId("manageLibraries");
        manageButton.setOnAction(e -> manageLibraries());
        RibbonGroup.tip(manageButton, tr("Bibliotheken verwalten"), null, tr("Bibliotheken anlegen, ordnen und "
                + "schreibschützen, z. B. eine zentrale Bibliothek auf dem Netzlaufwerk (libraries.json)."));
        RibbonGroup.small(folderButton, tr("Ordner öffnen"), Feather.FOLDER);
        folderButton.setId("openLibraryFolder");
        folderButton.setOnAction(e -> openFolder());
        RibbonGroup.tip(folderButton, tr("Ordner öffnen"), null,
                tr("Ordner der gewählten Bibliothek im Explorer öffnen."));
        return List.of(
                new RibbonGroup(tr("Abfragen"), newButton, RibbonGroup.stack(duplicateButton, renameButton,
                        deleteButton)),
                new RibbonGroup(tr("Speichern"), saveButton, RibbonGroup.stack(discardButton)),
                new RibbonGroup(tr("Testen"), testRibbonButton),
                new RibbonGroup(tr("Bibliotheken"), manageButton, RibbonGroup.stack(folderButton)));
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
    public boolean isDirty() {
        return dirty.get();
    }

    @Override
    public String unsavedLabel() {
        return tr("Bibliotheks-Abfrage „%s“", current == null ? "" : current.ref());
    }

    @Override
    public void refresh() {
        schema.clear();
        if (dirty.get()) {
            return;
        }
        loadLibrary();
        LibraryQuery fresh = current == null ? null : find(current.ref());
        rebuildTree(fresh == null ? null : fresh.ref());
        show(fresh, false);
    }

    @Override
    public boolean createNew() {
        create();
        return true;
    }

    @Override
    public boolean duplicateSelected() {
        if (duplicateButton.isDisabled()) {
            return false;
        }
        duplicate();
        return true;
    }

    @Override
    public boolean deleteSelected() {
        if (current == null || readOnly.get()) {
            return false;
        }
        delete();
        return true;
    }

    @Override
    public boolean rename() {
        if (renameButton.isDisabled()) {
            return false;
        }
        renameQuery();
        return true;
    }

    @Override
    public boolean run() {
        if (current == null) {
            return false;
        }
        test();
        return true;
    }

    @Override
    public boolean find() {
        search.requestFocus();
        search.selectAll();
        return true;
    }

    /** Gezeigte Abfrage (gespeicherter Stand); für Tests. */
    LibraryQuery current() {
        return current;
    }

    // --- Liste ---------------------------------------------------------------------------------

    private Node buildList() {
        Label heading = new Label(tr("Abfrage-Bibliothek"));
        heading.getStyleClass().add(Styles.TITLE_4);
        search.setId("librarySearch");
        search.setPromptText(tr("Suchen: ID, Titel, Beschreibung, Schlagwort"));
        search.textProperty().addListener((o, a, v) -> rebuildTree(current == null ? null : current.ref()));
        tree.setId("libraryTree");
        tree.setShowRoot(false);
        tree.setCellFactory(t -> new ItemCell());
        tree.getSelectionModel().selectedItemProperty().addListener((o, old, sel) -> selected(old, sel));
        tree.addEventHandler(KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.DELETE && deleteSelected()) {
                e.consume();
            }
        });
        tree.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.F2 && rename()) {
                e.consume();
            }
        });
        var newItem = Ui.menuItem("menu-newLibraryQuery", tr("Neue Abfrage"), Feather.PLUS_CIRCLE, this::create);
        var renameItem = Ui.menuItem("menu-renameLibraryQuery", tr("Umbenennen"), Feather.EDIT_3, this::renameQuery);
        var duplicateItem = Ui.menuItem("menu-duplicateLibraryQuery", tr("Duplizieren"), Feather.COPY,
                this::duplicate);
        var deleteItem = Ui.menuItem("menu-deleteLibraryQuery", tr("Löschen"), Feather.TRASH_2, this::delete);
        Ui.contextMenu(tree, () -> {
            renameItem.setDisable(renameButton.isDisabled());
            duplicateItem.setDisable(duplicateButton.isDisabled());
            deleteItem.setDisable(deleteButton.isDisabled());
        }, newItem, new javafx.scene.control.SeparatorMenuItem(), renameItem, duplicateItem,
                new javafx.scene.control.SeparatorMenuItem(), deleteItem);

        listProblems.setId("libraryProblems");
        Ui.wrap(listProblems);
        listProblems.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.DANGER);
        listProblems.managedProperty().bind(listProblems.visibleProperty());

        VBox left = new VBox(10, heading, search, tree, listProblems);
        left.getStyleClass().add("list-panel");
        left.setPadding(new Insets(24, 12, 24, 16));
        left.setMinWidth(220);
        left.setMaxWidth(420);
        VBox.setVgrow(tree, Priority.ALWAYS);
        return left;
    }

    /** Baumzeile: Symbol und Name; Abfragen mit Titel und ID, schreibgeschützte Bibliotheken mit Schloss. */
    private final class ItemCell extends TreeCell<Item> {
        @Override
        protected void updateItem(Item item, boolean isEmpty) {
            super.updateItem(item, isEmpty);
            setText(null);
            if (isEmpty || item == null) {
                setGraphic(null);
                return;
            }
            if (item.query() != null) {
                LibraryQuery q = item.query();
                String name = q.id().substring(q.id().lastIndexOf('/') + 1);
                String titleText = q.title().current().isEmpty() ? name : q.title().current();
                boolean draft = currentIsNew && current != null && current.ref().equals(q.ref());
                Label t = new Label(draft ? titleText + " *" : titleText);
                Label id = new Label(name);
                id.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
                HBox box = new HBox(6, Icons.of(Feather.FILE_TEXT, 14), t, id);
                box.setAlignment(Pos.CENTER_LEFT);
                setGraphic(box);
            } else if (item.folder() != null) {
                String name = item.folder().substring(item.folder().lastIndexOf('/') + 1);
                HBox box = new HBox(6, Icons.of(Feather.FOLDER, 14), new Label(name));
                box.setAlignment(Pos.CENTER_LEFT);
                setGraphic(box);
            } else {
                Label name = new Label(item.library().id());
                name.getStyleClass().add(Styles.TEXT_BOLD);
                HBox box = new HBox(6, Icons.of(Feather.BOOK, 14), name);
                if (item.library().config().description() != null) {
                    Label desc = new Label(item.library().config().description());
                    desc.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
                    box.getChildren().add(desc);
                }
                if (item.library().readOnly()) {
                    var lock = Icons.of(Feather.LOCK, 13);
                    javafx.scene.control.Tooltip.install(lock, new javafx.scene.control.Tooltip(
                            tr("Schreibgeschützt")));
                    box.getChildren().add(lock);
                }
                box.setAlignment(Pos.CENTER_LEFT);
                setGraphic(box);
            }
        }
    }

    private void loadLibrary() {
        try {
            library = new ConfigLoader().loadLibrary(workspace.librariesFile());
            libraryError = null;
        } catch (ConfigException e) {
            library = QueryLibrary.EMPTY;
            libraryError = tr("%s fehlerhaft: %s", LibrariesConfig.FILE_NAME, String.join("; ", e.problems()));
        }
        List<String> problems = new ArrayList<>();
        if (libraryError != null) {
            problems.add(libraryError);
        }
        problems.addAll(library.problems());
        listProblems.setText(problems.isEmpty() ? "" : tr("Fehlerhafte Dateien:") + "\n"
                + problems.stream().map(p -> "• " + p).collect(Collectors.joining("\n")));
        listProblems.setVisible(!problems.isEmpty());
        detail.set(tr("%d Abfragen in %d Bibliotheken", library.all().size(), library.libraries().size()));
    }

    /** Baum neu aufbauen (Suchtext beachten) und die Abfrage {@code selectRef} markieren. */
    private void rebuildTree(String selectRef) {
        switching = true;
        try {
            Predicate<LibraryQuery> filter = LibraryDialogs.filter(search.getText());
            boolean filtering = search.getText() != null && !search.getText().isBlank();
            List<LibraryQuery> all = new ArrayList<>(library.all());
            if (currentIsNew && current != null) {
                all.add(current);
            }
            all.sort(Comparator.comparing(LibraryQuery::id));
            TreeItem<Item> root = new TreeItem<>();
            TreeItem<Item> select = null;
            for (QueryLibrary.Library lib : library.libraries()) {
                TreeItem<Item> libItem = new TreeItem<>(new Item(lib, null, null));
                libItem.setExpanded(true);
                Map<String, TreeItem<Item>> folders = new LinkedHashMap<>();
                for (LibraryQuery q : all) {
                    if (!q.library().equals(lib.id()) || !filter.test(q)) {
                        continue;
                    }
                    TreeItem<Item> parent = folder(libItem, folders, lib, q.id());
                    TreeItem<Item> item = new TreeItem<>(new Item(lib, null, q));
                    parent.getChildren().add(item);
                    if (q.ref().equals(selectRef)) {
                        select = item;
                    }
                }
                if (!filtering || !libItem.getChildren().isEmpty()) {
                    root.getChildren().add(libItem);
                }
            }
            tree.setRoot(root);
            if (select != null) {
                tree.getSelectionModel().select(select);
                int row = tree.getRow(select);
                if (row >= 0) {
                    tree.scrollTo(Math.max(0, row - 3));
                }
            } else {
                tree.getSelectionModel().clearSelection();
            }
        } finally {
            switching = false;
        }
    }

    /** Ordnerknoten zu einer Abfrage-ID (verschachtelt, bei Bedarf angelegt). */
    private static TreeItem<Item> folder(TreeItem<Item> libItem, Map<String, TreeItem<Item>> folders,
                                         QueryLibrary.Library lib, String queryId) {
        TreeItem<Item> parent = libItem;
        int slash = queryId.indexOf('/');
        while (slash >= 0) {
            String path = queryId.substring(0, slash);
            TreeItem<Item> existing = folders.get(path);
            if (existing == null) {
                existing = new TreeItem<>(new Item(lib, path, null));
                existing.setExpanded(true);
                parent.getChildren().add(existing);
                folders.put(path, existing);
            }
            parent = existing;
            slash = queryId.indexOf('/', slash + 1);
        }
        return parent;
    }

    private void selected(TreeItem<Item> old, TreeItem<Item> sel) {
        if (switching) {
            return;
        }
        LibraryQuery q = sel == null || sel.getValue() == null ? null : sel.getValue().query();
        if (q == null || current != null && q.ref().equals(current.ref())) {
            return;
        }
        boolean rebuild = currentIsNew || dirty.get();
        if (!leaveAllowed()) {
            switching = true;
            tree.getSelectionModel().select(old);
            switching = false;
            return;
        }
        show(q, false);
        if (rebuild) {
            // Entwurf gespeichert oder verworfen: Baum neu, aber erst nach diesem Auswahl-Ereignis
            String ref = q.ref();
            javafx.application.Platform.runLater(() -> rebuildTree(ref));
        }
    }

    /** Zeigt die Abfrage {@code ref} (z. B. „In Bibliothek öffnen“ im Abfrage-Editor). */
    void select(String ref) {
        LibraryQuery q = find(ref);
        if (q == null) {
            loadLibrary();
            q = find(ref);
        }
        if (q == null) {
            showBanner(String.join("; ", library.find(ref).problems()), Styles.DANGER);
            return;
        }
        if (current != null && current.ref().equals(q.ref())) {
            return;
        }
        if (!leaveAllowed()) {
            return;
        }
        search.setText("");
        rebuildTree(q.ref());
        show(q, false);
    }

    private LibraryQuery find(String ref) {
        var lookup = library.find(ref);
        return lookup.found() ? lookup.query() : null;
    }

    // --- Formular ------------------------------------------------------------------------------

    private Node buildDetail() {
        Label unsaved = new Label(tr("Ungespeicherte Änderungen"));
        unsaved.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.WARNING);
        unsaved.visibleProperty().bind(dirty);
        unsaved.managedProperty().bind(dirty);
        title.setId("libraryQueryTitle");
        subtitle.setId("libraryQueryRef");
        subtitle.getStyleClass().add(Styles.TEXT_MUTED);
        subtitle.setWrapText(true);
        HBox header = Ui.pageHeader(title, new VBox(2, subtitle, unsaved));

        banner.setId("libraryBanner");
        Ui.wrap(banner);
        banner.setMaxWidth(Double.MAX_VALUE);
        hideBanner();
        readOnlyHint.setId("libraryReadOnly");
        readOnlyHint.setGraphic(Icons.of(Feather.LOCK, 14));
        Ui.wrap(readOnlyHint);
        readOnlyHint.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.WARNING);
        readOnlyHint.visibleProperty().bind(readOnly);
        readOnlyHint.managedProperty().bind(readOnly);

        // Beschreibung
        titleDe.setId("lib-titleDe");
        titleEn.setId("lib-titleEn");
        area(descDe, "lib-descDe");
        area(descEn, "lib-descEn");
        source.setId("lib-source");
        source.setEditable(true);
        source.setPromptText(tr("ohne: Bindings geben eine an"));
        source.setMaxWidth(Double.MAX_VALUE);
        tags.setId("lib-tags");
        tags.setPromptText(tr("Schlagworte, durch Komma getrennt"));
        GridPane general = new GridPane();
        general.setHgap(12);
        general.setVgap(10);
        general.getColumnConstraints().addAll(labelColumn(), growing(), labelColumn(), growing());
        general.addRow(0, label(tr("Titel (Deutsch)")), titleDe, label(tr("Titel (Englisch)")), titleEn);
        general.addRow(1, label(tr("Beschreibung (Deutsch)")), descDe, label(tr("Beschreibung (Englisch)")), descEn);
        general.addRow(2, label(tr("Datenquelle")), source, label(tr("Schlagworte")), tags);
        VBox generalCard = Ui.card(tr("Beschreibung"), tr("Titel und Beschreibung zeigt die Auswahl im Abfrage-Editor "
                + "in der Sprache der Oberfläche; die Datenquelle gilt, wenn das Binding keine eigene angibt."),
                general);

        // SQL und Parameter
        sql.setId("lib-sql");
        sql.setPrefRowCount(10);
        double remembered = settings.size("sql.library", -1);
        if (remembered > 0) {
            sql.setPrefHeight(remembered);
        }
        sql.setOnResized(h -> settings.setSize("sql.library", h));
        sql.setCompletionSource(new SqlEditor.CompletionSource() {
            @Override
            public List<TableInfo> tables(Runnable onLoaded) {
                String sid = sourceId();
                if (sid == null) {
                    return List.of();
                }
                if (!schema.known(sid) || schema.state(sid).loading()) {
                    schema.request(sid, onLoaded);
                }
                return schema.state(sid).tables();
            }

            @Override
            public Collection<String> parameters() {
                return displayedParameters();
            }
        });
        sql.textProperty().addListener((o, a, v) -> {
            syncParameters();
            formChanged();
        });
        paramsGrid.setId("lib-parameters");
        paramsGrid.setHgap(10);
        paramsGrid.setVgap(6);
        paramsHint.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
        paramsHint.setWrapText(true);
        VBox sqlCard = Ui.card(tr("Abfrage und Parameter"), tr("Nur lesende Abfragen. Jedes :name im SQL ist ein "
                + "Parameter; Typ, Standardwert und Beschreibung stehen darunter. Ohne Standardwert muss jede "
                + "Präsentation einen Wert liefern (gleichnamiger Parameter oder Zuordnung)."),
                sql, paramsGrid, paramsHint);

        // Ergebnisspalten
        columnsGrid.setId("lib-columns");
        columnsGrid.setHgap(10);
        columnsGrid.setVgap(6);
        addColumn.setId("addLibraryColumn");
        addColumn.getStyleClass().add(Styles.FLAT);
        addColumn.setOnAction(e -> {
            columnRows.add(columnRow(new LibraryColumn("", ParameterType.STRING, null)));
            rebuildColumns();
            columnRows.getLast().name().requestFocus();
            formChanged();
        });
        adoptColumns.setId("adoptLibraryColumns");
        adoptColumns.getStyleClass().add(Styles.FLAT);
        adoptColumns.setDisable(true);
        adoptColumns.setOnAction(e -> adoptTestedColumns());
        VBox columnsCard = Ui.card(tr("Ergebnisspalten"), tr("Optional: beschreibt die Spalten des Ergebnisses für "
                + "alle, die die Abfrage verwenden (Tabellen- und Chart-Bindings)."),
                columnsGrid, new HBox(8, addColumn, adoptColumns));

        // Test
        testGrid.setHgap(10);
        testGrid.setVgap(6);
        testButton.setId("testLibraryQuery");
        testButton.setOnAction(e -> test());
        previewInfo.setId("libraryPreviewInfo");
        Ui.wrap(previewInfo);
        preview.setId("libraryPreview");
        preview.setPrefHeight(220);
        preview.setPlaceholder(new Label(tr("Noch nicht getestet")));
        preview.getStyleClass().addAll(Styles.STRIPED, Styles.DENSE);
        VBox testCard = Ui.card(tr("Abfrage testen"), tr("Leere Testwerte: Standardwert des Parameters. Datumswerte "
                + "auch relativ, z. B. endOfMonth(-1)."), testGrid, new HBox(10, testButton, previewInfo), preview);

        // Verwendungen
        usages.setId("libraryUsages");
        usages.setPrefHeight(130);
        usages.setPlaceholder(new Label(tr("Von keiner Präsentation verwendet.")));
        usages.setCellFactory(l -> new ListCell<>() {
            @Override
            protected void updateItem(Workspace.LibraryUsage u, boolean isEmpty) {
                super.updateItem(u, isEmpty);
                setText(isEmpty || u == null ? null : u.presentation() + " – " + u.element());
                setGraphic(isEmpty || u == null ? null : Icons.of(Feather.FILE_TEXT, 14));
            }
        });
        usages.setOnMouseClicked(e -> {
            if (e.getButton() == MouseButton.PRIMARY && e.getClickCount() == 2) {
                openSelectedUsage();
            }
        });
        usages.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ENTER) {
                openSelectedUsage();
            }
        });
        VBox usagesCard = Ui.card(tr("Verwendet in"), tr("Doppelklick öffnet die Präsentation beim Binding."), usages);

        for (TextInputControl field : List.of(titleDe, titleEn, descDe, descEn, tags)) {
            field.textProperty().addListener((o, a, v) -> formChanged());
        }
        titleDe.textProperty().addListener((o, a, v) -> updateTitle());
        titleEn.textProperty().addListener((o, a, v) -> updateTitle());
        source.valueProperty().addListener((o, a, v) -> formChanged());
        source.getEditor().textProperty().addListener((o, a, v) -> formChanged());

        form.getChildren().setAll(readOnlyHint, generalCard, sqlCard, columnsCard, testCard, usagesCard);
        Button create = new Button(tr("Neue Abfrage"), Icons.of(Feather.PLUS));
        create.setId("emptyNewLibraryQuery");
        create.setOnAction(e -> create());
        empty.getChildren().setAll(Ui.emptyState(Feather.BOOK, tr("Keine Abfrage gewählt"),
                tr("Links eine Abfrage wählen oder eine neue anlegen. Bibliotheks-Abfragen lassen sich in allen "
                        + "Präsentationen verwenden („Aus Bibliothek“ im Abfrage-Editor)."), create));

        VBox page = new VBox(16, header, banner, form, empty);
        page.getStyleClass().addAll("page", "content-area");
        ScrollPane scroll = new ScrollPane(page);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().addAll("content-area", Tweaks.EDGE_TO_EDGE);
        return scroll;
    }

    private static ColumnConstraints labelColumn() {
        ColumnConstraints c = new ColumnConstraints();
        c.setMinWidth(Region.USE_PREF_SIZE);
        return c;
    }

    private static ColumnConstraints growing() {
        ColumnConstraints c = new ColumnConstraints();
        c.setHgrow(Priority.ALWAYS);
        c.setMinWidth(160);
        return c;
    }

    private static void area(TextArea area, String id) {
        area.setId(id);
        area.setPrefRowCount(3);
        area.setWrapText(true);
    }

    private static Label label(String text) {
        Label label = new Label(text);
        label.setMinWidth(Region.USE_PREF_SIZE);
        return label;
    }

    private static Label header(String text) {
        Label label = new Label(text);
        label.setMinWidth(Region.USE_PREF_SIZE);
        label.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
        return label;
    }

    private static ComboBox<ParameterType> typeBox(ParameterType value) {
        ComboBox<ParameterType> type = new ComboBox<>(FXCollections.observableArrayList(ParameterType.values()));
        type.setConverter(LibraryDialogs.typeConverter());
        type.setValue(value == null ? ParameterType.STRING : value);
        type.setMinWidth(Region.USE_PREF_SIZE);
        return type;
    }

    /** Zeigt eine Abfrage im Formular; {@code null} = leerer Zustand. */
    private void show(LibraryQuery q, boolean isNew) {
        updating = true;
        try {
            current = q;
            currentIsNew = q != null && isNew;
            hasCurrent.set(q != null);
            form.setVisible(q != null);
            form.setManaged(q != null);
            empty.setVisible(q == null);
            empty.setManaged(q == null);
            hideBanner();
            clearPreview();
            if (q == null) {
                title.setText(tr("Abfrage-Bibliothek"));
                subtitle.setText(library.libraries().isEmpty() ? tr("Keine Bibliothek eingerichtet.")
                        : library.libraries().stream().map(l -> l.id() + ": " + l.dir())
                                .collect(Collectors.joining("\n")));
                readOnly.set(false);
                usages.getItems().clear();
                dirty.set(false);
                return;
            }
            QueryLibrary.Library lib = library.library(q.library()).orElse(null);
            readOnly.set(lib == null || lib.readOnly());
            readOnlyHint.setText(tr("Die Bibliothek „%s“ ist schreibgeschützt. „Duplizieren“ legt eine bearbeitbare "
                    + "Kopie in einer eigenen Bibliothek an.", q.library()));
            titleDe.setText(q.title().de());
            titleEn.setText(q.title().en());
            descDe.setText(q.description().de());
            descEn.setText(q.description().en());
            source.getItems().setAll(dataSourceIds());
            source.setValue(q.source());
            source.getEditor().setText(q.source() == null ? "" : q.source());
            tags.setText(String.join(", ", q.tags()));
            paramRows.clear();
            paramOrder.clear();
            for (LibraryParameter p : q.parameters()) {
                paramOrder.add(p.name());
                paramRows.put(p.name(), paramRow(p));
            }
            columnRows.clear();
            q.columns().forEach(c -> columnRows.add(columnRow(c)));
            rebuildColumns();
            sql.setText(q.sql());
            syncParameters();
            boolean ro = readOnly.get();
            for (TextInputControl field : List.of(titleDe, titleEn, descDe, descEn, tags)) {
                field.setEditable(!ro);
            }
            source.setDisable(ro);
            sql.setEditable(!ro);
            paramsGrid.setDisable(ro);
            columnsGrid.setDisable(ro);
            addColumn.setDisable(ro);
            loadedStamp = currentIsNew ? null : FileStamps.of(q.file());
            loadUsages();
            updateTitle();
            dirty.set(currentIsNew);
        } finally {
            updating = false;
        }
    }

    private void updateTitle() {
        if (current == null) {
            return;
        }
        String t = (english() ? titleEn : titleDe).getText();
        if (t == null || t.isBlank()) {
            t = (english() ? titleDe : titleEn).getText();
        }
        title.setText(t == null || t.isBlank() ? current.id() : t);
        subtitle.setText(current.ref() + "  ·  " + current.file());
    }

    private static boolean english() {
        return com.pptupdater.core.i18n.I18n.english();
    }

    private List<String> dataSourceIds() {
        List<String> ids = new ArrayList<>();
        ids.add("");
        try {
            testDataSources().datasources().forEach(ds -> ids.add(ds.id()));
        } catch (ConfigException e) {
            // fehlerhafte datasources.json: Datenquelle bleibt frei eingebbar
        }
        return ids;
    }

    private void loadUsages() {
        if (current == null || currentIsNew) {
            usages.getItems().clear();
            return;
        }
        try {
            usages.getItems().setAll(workspace.libraryUsages(library, current));
        } catch (IOException e) {
            usages.getItems().clear();
        }
    }

    private void openSelectedUsage() {
        Workspace.LibraryUsage u = usages.getSelectionModel().getSelectedItem();
        if (u != null) {
            openUsage.accept(u);
        }
    }

    private void formChanged() {
        if (!updating && current != null) {
            dirty.set(true);
        }
    }

    private String sourceId() {
        String text = source.isEditable() ? source.getEditor().getText() : source.getValue();
        return text == null || text.isBlank() ? null : text.strip();
    }

    // --- Parameter und Spalten -----------------------------------------------------------------

    private ParamRow paramRow(LibraryParameter p) {
        TextField def = new TextField(p.defaultValue() == null ? "" : p.defaultValue());
        def.setPromptText(tr("ohne"));
        def.setPrefColumnCount(10);
        TextField de = new TextField(p.description().de());
        TextField en = new TextField(p.description().en());
        ComboBox<ParameterType> type = typeBox(p.type());
        type.valueProperty().addListener((o, a, v) -> formChanged());
        for (TextField f : List.of(def, de, en)) {
            f.textProperty().addListener((o, a, v) -> formChanged());
        }
        def.textProperty().addListener((o, a, v) -> rebuildTestInputs());
        return new ParamRow(type, def, de, en);
    }

    /** Parameter in Anzeigereihenfolge: bisherige Reihenfolge, dann neue in der Reihenfolge im SQL. */
    private List<String> displayedParameters() {
        Collection<String> inSql;
        try {
            inSql = NamedParameterSql.parse(sql.getText() == null ? "" : sql.getText()).parameterNames();
        } catch (RuntimeException e) {
            inSql = paramOrder;
        }
        LinkedHashSet<String> names = new LinkedHashSet<>();
        for (String n : paramOrder) {
            if (inSql.contains(n)) {
                names.add(n);
            }
        }
        names.addAll(inSql);
        return List.copyOf(names);
    }

    /** Parameterraster an die {@code :name} im SQL anpassen; Eingaben entfernter Parameter bleiben gemerkt. */
    private void syncParameters() {
        List<String> names = displayedParameters();
        for (String n : names) {
            if (!paramOrder.contains(n)) {
                paramOrder.add(n);
            }
            paramRows.computeIfAbsent(n, k -> paramRow(new LibraryParameter(k, guessType(k), null, null)));
        }
        paramsGrid.getChildren().clear();
        if (!names.isEmpty()) {
            paramsGrid.addRow(0, header(tr("Parameter")), header(tr("Typ")), header(tr("Standardwert")),
                    header(tr("Beschreibung (Deutsch)")), header(tr("Beschreibung (Englisch)")));
        }
        int r = 1;
        for (String n : names) {
            ParamRow row = paramRows.get(n);
            row.type().setId("lib-param-type-" + n);
            row.defaultValue().setId("lib-param-default-" + n);
            row.de().setId("lib-param-de-" + n);
            row.en().setId("lib-param-en-" + n);
            Label name = new Label(":" + n);
            name.setMinWidth(Region.USE_PREF_SIZE);
            paramsGrid.addRow(r++, name, row.type(), row.defaultValue(), row.de(), row.en());
            GridPane.setHgrow(row.de(), Priority.ALWAYS);
            GridPane.setHgrow(row.en(), Priority.ALWAYS);
        }
        paramsHint.setText(names.isEmpty() ? tr("Keine Parameter: :name im SQL legt einen an.") : "");
        paramsHint.setVisible(names.isEmpty());
        paramsHint.setManaged(names.isEmpty());
        rebuildTestInputs();
    }

    /** Typvorschlag für einen neuen Parameter nach seinem Namen. */
    static ParameterType guessType(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        if (n.contains("datum") || n.contains("date") || n.contains("asOfDate") || n.contains("tag")
                || n.startsWith("asof") || n.endsWith("von") || n.endsWith("bis") || n.endsWith("from")
                || n.endsWith("until") || n.equals("to")) {
            return ParameterType.DATE;
        }
        if (n.startsWith("anzahl") || n.startsWith("jahre") || n.startsWith("limit") || n.startsWith("top")
                || n.startsWith("count") || n.startsWith("years") || n.equals("n")) {
            return ParameterType.NUMBER;
        }
        return ParameterType.STRING;
    }

    private ColumnRow columnRow(LibraryColumn c) {
        TextField name = new TextField(c.name());
        name.setPrefColumnCount(12);
        TextField de = new TextField(c.description().de());
        TextField en = new TextField(c.description().en());
        ComboBox<ParameterType> type = typeBox(c.type());
        type.valueProperty().addListener((o, a, v) -> formChanged());
        for (TextField f : List.of(name, de, en)) {
            f.textProperty().addListener((o, a, v) -> formChanged());
        }
        return new ColumnRow(name, type, de, en);
    }

    private void rebuildColumns() {
        columnsGrid.getChildren().clear();
        if (!columnRows.isEmpty()) {
            columnsGrid.addRow(0, header(tr("Spalte")), header(tr("Typ")), header(tr("Beschreibung (Deutsch)")),
                    header(tr("Beschreibung (Englisch)")));
        }
        for (int i = 0; i < columnRows.size(); i++) {
            ColumnRow row = columnRows.get(i);
            row.name().setId("lib-column-name-" + i);
            row.type().setId("lib-column-type-" + i);
            row.de().setId("lib-column-de-" + i);
            row.en().setId("lib-column-en-" + i);
            Button remove = new Button(null, Icons.of(Feather.X));
            remove.setId("lib-column-remove-" + i);
            remove.getStyleClass().addAll(Styles.BUTTON_ICON, Styles.FLAT);
            remove.setTooltip(new javafx.scene.control.Tooltip(tr("Spalte entfernen")));
            remove.setOnAction(e -> {
                columnRows.remove(row);
                rebuildColumns();
                formChanged();
            });
            columnsGrid.addRow(i + 1, row.name(), row.type(), row.de(), row.en(), remove);
            GridPane.setHgrow(row.de(), Priority.ALWAYS);
            GridPane.setHgrow(row.en(), Priority.ALWAYS);
        }
    }

    /** Spalten des letzten Testergebnisses ergänzen (Typ nach dem ersten Wert). */
    private void adoptTestedColumns() {
        if (lastResult == null) {
            return;
        }
        List<Object> first = lastResult.isEmpty() ? List.of() : lastResult.rows().getFirst();
        int added = 0;
        for (int i = 0; i < lastResult.columns().size(); i++) {
            String name = lastResult.columns().get(i);
            if (columnRows.stream().anyMatch(r -> name.equalsIgnoreCase(r.name().getText().strip()))) {
                continue;
            }
            Object value = i < first.size() ? first.get(i) : null;
            columnRows.add(columnRow(new LibraryColumn(name, typeOf(value), null)));
            added++;
        }
        if (added > 0) {
            rebuildColumns();
            formChanged();
        }
    }

    static ParameterType typeOf(Object value) {
        if (value instanceof Number) {
            return ParameterType.NUMBER;
        }
        if (value instanceof java.time.temporal.Temporal || value instanceof java.util.Date) {
            return ParameterType.DATE;
        }
        return ParameterType.STRING;
    }

    /** Abfrage aus dem Formular (Bibliothek, ID und Datei der gezeigten Abfrage). */
    private LibraryQuery formValue() {
        List<LibraryParameter> params = new ArrayList<>();
        for (String n : displayedParameters()) {
            ParamRow row = paramRows.get(n);
            if (row != null) {
                params.add(new LibraryParameter(n, row.type().getValue(), row.defaultValue().getText(),
                        new LocalizedText(row.de().getText(), row.en().getText())));
            }
        }
        List<LibraryColumn> columns = new ArrayList<>();
        for (ColumnRow row : columnRows) {
            if (!row.name().getText().isBlank()) {
                columns.add(new LibraryColumn(row.name().getText().strip(), row.type().getValue(),
                        new LocalizedText(row.de().getText(), row.en().getText())));
            }
        }
        List<String> tagList = new ArrayList<>();
        for (String t : tags.getText().split(",")) {
            if (!t.isBlank()) {
                tagList.add(t.strip());
            }
        }
        return new LibraryQuery(current.library(), current.id(), current.file(),
                new LocalizedText(titleDe.getText(), titleEn.getText()),
                new LocalizedText(descDe.getText(), descEn.getText()), sourceId(), tagList, params, columns,
                sql.getText());
    }

    // --- Speichern, Verwerfen, Anlegen, Umbenennen, Löschen ------------------------------------

    @Override
    public boolean save() {
        if (current == null || !dirty.get() || readOnly.get()) {
            return false;
        }
        LibraryQuery q = formValue();
        List<String> problems = new ArrayList<>();
        try {
            LibraryQueryParser.parse(q.library(), q.id(), q.file(), LibraryQueryParser.format(q));
        } catch (ConfigException e) {
            problems.addAll(e.problems());
        } catch (IllegalArgumentException e) {
            problems.add(String.valueOf(e.getMessage()));
        }
        if (currentIsNew && Files.exists(q.file())) {
            problems.add(tr("Die Abfrage %s gibt es schon", q.ref()));
        }
        if (!problems.isEmpty()) {
            showBanner(tr("Nicht gespeichert:\n%s", problems.stream().map(p -> "• " + p)
                    .collect(Collectors.joining("\n"))), Styles.DANGER);
            return false;
        }
        if (!currentIsNew && FileStamps.changedSince(q.file(), loadedStamp)
                && !FileStamps.confirmOverwrite(dialogs, tr("Die Abfrage %s", q.ref()))) {
            return false;
        }
        try {
            Workspace.saveLibraryQuery(q);
        } catch (IOException e) {
            showBanner(tr("Speichern fehlgeschlagen: %s", e.getMessage()), Styles.DANGER);
            return false;
        }
        library.invalidate();
        loadLibrary();
        LibraryQuery saved = find(q.ref());
        dirty.set(false);
        currentIsNew = false;
        rebuildTree(q.ref());
        show(saved != null ? saved : q, false);
        List<String> warnings = LibraryQueryParser.warnings(q);
        if (!warnings.isEmpty()) {
            showBanner(tr("Gespeichert. Hinweise:\n%s", warnings.stream().map(w -> "• " + w)
                    .collect(Collectors.joining("\n"))), Styles.WARNING);
        }
        toasts.success(tr("Gespeichert."));
        return true;
    }

    private void discard() {
        if (current == null) {
            return;
        }
        if (currentIsNew) {
            dirty.set(false);
            current = null;
            currentIsNew = false;
            rebuildTree(null);
            show(null, false);
        } else {
            show(current, false);
        }
    }

    /** Rückfrage wie in Office, wenn die gezeigte Abfrage ungespeicherte Änderungen hat. */
    private boolean leaveAllowed() {
        if (!dirty.get()) {
            return true;
        }
        return switch (dialogs.askSave(tr("Möchten Sie die Änderungen an „%s“ speichern?", current.ref()),
                tr("Wenn Sie nicht speichern, gehen die Änderungen verloren."))) {
            case SAVE -> save();
            case DONT_SAVE -> {
                dirty.set(false);
                if (currentIsNew) {
                    current = null;
                    currentIsNew = false;
                }
                yield true;
            }
            case CANCEL -> false;
        };
    }

    private List<QueryLibrary.Library> writable() {
        return library.libraries().stream().filter(l -> !l.readOnly()).toList();
    }

    private Item selectedItem() {
        TreeItem<Item> sel = tree.getSelectionModel().getSelectedItem();
        return sel == null ? null : sel.getValue();
    }

    /** Bibliothek für neue Abfragen und Kopien: die gewählte, wenn beschreibbar, sonst die erste beschreibbare. */
    private Optional<QueryLibrary.Library> targetLibrary(String preferred) {
        List<QueryLibrary.Library> writable = writable();
        if (writable.isEmpty()) {
            dialogs.inform(tr("Keine beschreibbare Bibliothek"), tr("Alle Bibliotheken sind schreibgeschützt. Unter "
                    + "„Bibliotheken verwalten“ eine eigene Bibliothek anlegen."));
            return Optional.empty();
        }
        return writable.stream().filter(l -> l.id().equals(preferred)).findFirst().or(() -> Optional.of(
                writable.getFirst()));
    }

    /** Fragt eine ID ab und prüft sie; leer, wenn abgebrochen oder ungültig (Meldung im Banner). */
    private Optional<String> askId(String dialogTitle, String text, String suggestion, QueryLibrary.Library lib) {
        Optional<String> answer = dialogs.askText(dialogTitle, text, suggestion).map(String::strip)
                .map(s -> s.endsWith(".sql") ? s.substring(0, s.length() - 4) : s);
        if (answer.isEmpty()) {
            return answer;
        }
        String id = answer.get();
        if (!LibraryAdoption.validId(id)) {
            showBanner(LibraryAdoption.invalidId(id), Styles.DANGER);
            return Optional.empty();
        }
        if (Files.exists(lib.file(id))) {
            showBanner(tr("Die Abfrage %s gibt es schon", lib.id() + ":" + id), Styles.DANGER);
            return Optional.empty();
        }
        return answer;
    }

    private void create() {
        if (!leaveAllowed()) {
            return;
        }
        Item sel = selectedItem();
        Optional<QueryLibrary.Library> lib = targetLibrary(sel == null ? null : sel.library().id());
        if (lib.isEmpty()) {
            return;
        }
        String folder = sel == null || !sel.library().id().equals(lib.get().id()) ? "" : sel.folderForNew();
        String suggestion = (folder.isEmpty() ? "" : folder + "/") + "neue-abfrage";
        Optional<String> id = askId(tr("Neue Abfrage"), tr("ID in der Bibliothek „%s“ (Ordner/Name, z. B. "
                + "funds/master-data):", lib.get().id()), suggestion, lib.get());
        if (id.isEmpty()) {
            if (current == null) {
                rebuildTree(null);
                show(null, false);
            }
            return;
        }
        String name = id.get().substring(id.get().lastIndexOf('/') + 1);
        LibraryQuery draft = new LibraryQuery(lib.get().id(), id.get(), lib.get().file(id.get()),
                new LocalizedText(name, name), LocalizedText.EMPTY, null, List.of(), List.of(), List.of(), "SELECT ");
        currentIsNew = true;
        current = draft;
        rebuildTree(draft.ref());
        show(draft, true);
        titleDe.requestFocus();
        titleDe.selectAll();
    }

    private void duplicate() {
        if (current == null || !leaveAllowed() || current == null || currentIsNew) {
            return;
        }
        Optional<QueryLibrary.Library> lib = targetLibrary(current.library());
        if (lib.isEmpty()) {
            return;
        }
        Optional<String> id = askId(tr("Abfrage duplizieren"), tr("ID der Kopie in der Bibliothek „%s“:",
                lib.get().id()), current.id() + "-kopie", lib.get());
        if (id.isEmpty()) {
            return;
        }
        LibraryQuery copy = current.withLocation(lib.get().id(), id.get(), lib.get().file(id.get()));
        try {
            Workspace.saveLibraryQuery(copy);
        } catch (IOException e) {
            showBanner(tr("Kopie nicht angelegt: %s", e.getMessage()), Styles.DANGER);
            return;
        }
        library.invalidate();
        loadLibrary();
        rebuildTree(copy.ref());
        show(Optional.ofNullable(find(copy.ref())).orElse(copy), false);
        toasts.success(tr("Kopie %s angelegt.", copy.ref()));
    }

    private void renameQuery() {
        if (current == null || readOnly.get() || !leaveAllowed() || current == null) {
            return;
        }
        if (currentIsNew) {
            // Entwurf: nur die ID ändern
            QueryLibrary.Library lib = library.library(current.library()).orElseThrow();
            askId(tr("Abfrage umbenennen"), tr("Neue ID (Ordner/Name):"), current.id(), lib).ifPresent(id -> {
                LibraryQuery moved = formValueAt(lib, id);
                current = moved;
                rebuildTree(moved.ref());
                show(moved, true);
            });
            return;
        }
        QueryLibrary.Library lib = library.library(current.library()).orElseThrow();
        Optional<String> id = askId(tr("Abfrage umbenennen"), tr("Neue ID (Ordner/Name); Präsentationen, die die "
                + "Abfrage verwenden, werden angepasst:"), current.id(), lib);
        if (id.isEmpty() || id.get().equals(current.id())) {
            return;
        }
        List<Workspace.LibraryUsage> used;
        try {
            used = workspace.libraryUsages(library, current);
        } catch (IOException e) {
            used = List.of();
        }
        long presentations = used.stream().map(Workspace.LibraryUsage::presentationId).distinct().count();
        if (presentations > 0 && !dialogs.confirm(tr("Abfrage umbenennen?"), tr("%s wird in %d Präsentationen "
                + "verwendet. Die Verweise werden auf %s umgestellt.", current.ref(), presentations,
                lib.id() + ":" + id.get()), tr("Umbenennen"))) {
            return;
        }
        LibraryQuery old = current;
        LibraryQuery moved = old.withLocation(lib.id(), id.get(), lib.file(id.get()));
        int changed;
        try {
            Workspace.saveLibraryQuery(moved);
            library.invalidate();
            var lookup = library.find(moved.id());
            String ref = lookup.found() && lookup.query().ref().equals(moved.ref()) ? moved.id() : moved.ref();
            changed = workspace.renameLibraryReferences(library, old, ref);
            Workspace.deleteLibraryQuery(lib, old);
        } catch (IOException e) {
            showBanner(tr("Umbenennen fehlgeschlagen: %s", e.getMessage()), Styles.DANGER);
            return;
        }
        library.invalidate();
        loadLibrary();
        rebuildTree(moved.ref());
        show(Optional.ofNullable(find(moved.ref())).orElse(moved), false);
        toasts.success(changed == 0 ? tr("Umbenannt.") : tr("Umbenannt; %d Präsentationen angepasst.", changed));
    }

    /** Entwurf aus dem Formular unter einer anderen ID. */
    private LibraryQuery formValueAt(QueryLibrary.Library lib, String id) {
        return formValue().withLocation(lib.id(), id, lib.file(id));
    }

    private void delete() {
        if (current == null) {
            return;
        }
        if (currentIsNew) {
            discard();
            return;
        }
        if (readOnly.get()) {
            return;
        }
        List<Workspace.LibraryUsage> used;
        try {
            used = workspace.libraryUsages(library, current);
        } catch (IOException e) {
            used = List.of();
        }
        if (!used.isEmpty()) {
            dialogs.inform(tr("Abfrage wird noch verwendet"), tr("%s wird noch verwendet und lässt sich erst löschen, "
                    + "wenn keine Präsentation sie mehr nutzt:\n%s", current.ref(), used.stream()
                    .map(u -> "• " + u.presentation() + " – " + u.element()).collect(Collectors.joining("\n"))));
            return;
        }
        if (!dialogs.confirm(tr("Abfrage „%s“ löschen?", current.ref()), tr("Die Datei %s wird gelöscht.",
                current.file()), tr("Löschen"))) {
            return;
        }
        try {
            Workspace.deleteLibraryQuery(library.library(current.library()).orElseThrow(), current);
        } catch (IOException e) {
            showBanner(tr("Löschen fehlgeschlagen: %s", e.getMessage()), Styles.DANGER);
            return;
        }
        dirty.set(false);
        library.invalidate();
        loadLibrary();
        rebuildTree(null);
        show(null, false);
    }

    // --- Bibliotheken --------------------------------------------------------------------------

    private void manageLibraries() {
        if (!leaveAllowed()) {
            return;
        }
        LibrariesConfig config;
        try {
            config = workspace.loadLibraries();
        } catch (ConfigException e) {
            config = LibrariesConfig.DEFAULT;
        }
        Path file = workspace.librariesFile();
        FileTime stamp = FileStamps.of(file);
        Optional<LibrariesConfig> changed = dialogs.editLibraries(config, file.getParent());
        if (changed.isEmpty()) {
            return;
        }
        if (FileStamps.changedSince(file, stamp)
                && !FileStamps.confirmOverwrite(dialogs, tr("Die Datei %s", LibrariesConfig.FILE_NAME))) {
            return;
        }
        try {
            workspace.saveLibraries(changed.get());
        } catch (IOException e) {
            showBanner(tr("Speichern fehlgeschlagen: %s", e.getMessage()), Styles.DANGER);
            return;
        }
        loadLibrary();
        for (QueryLibrary.Library lib : library.libraries()) {
            // eigene Bibliotheken anlegen, damit man gleich Abfragen speichern kann
            if (!lib.readOnly() && !Files.exists(lib.dir())) {
                try {
                    Files.createDirectories(lib.dir());
                } catch (IOException e) {
                    // fehlender Ordner erscheint unter den Problemen der Liste
                }
            }
        }
        loadLibrary();
        LibraryQuery keep = current == null || currentIsNew ? null : find(current.ref());
        rebuildTree(keep == null ? null : keep.ref());
        show(keep, false);
        toasts.success(tr("Bibliotheken gespeichert."));
    }

    private void openFolder() {
        Item sel = selectedItem();
        String id = sel != null ? sel.library().id() : current != null ? current.library() : null;
        Optional<QueryLibrary.Library> lib = id != null ? library.library(id)
                : library.libraries().stream().findFirst();
        lib.map(QueryLibrary.Library::dir).filter(Files::isDirectory).ifPresentOrElse(opener::open,
                () -> showBanner(tr("Ordner der Bibliothek nicht gefunden."), Styles.DANGER));
    }

    // --- Testen --------------------------------------------------------------------------------

    private void rebuildTestInputs() {
        Map<String, String> previous = new LinkedHashMap<>();
        testInputs.forEach((n, f) -> previous.put(n, f.getText()));
        testInputs.clear();
        testGrid.getChildren().clear();
        int col = 0;
        int row = 0;
        for (String n : displayedParameters()) {
            ParamRow p = paramRows.get(n);
            TextField field = new TextField(previous.getOrDefault(n, ""));
            field.setId("libtest-" + n);
            String def = p == null ? "" : p.defaultValue().getText();
            field.setPromptText(def == null || def.isBlank() ? tr("Wert angeben") : tr("Standard: %s", def));
            field.setPrefColumnCount(12);
            testInputs.put(n, field);
            testGrid.add(label(":" + n), col, row);
            testGrid.add(field, col + 1, row);
            col += 2;
            if (col >= 6) {
                col = 0;
                row++;
            }
        }
    }

    private void test() {
        if (current == null) {
            return;
        }
        LibraryQuery q = formValue();
        if (q.source() == null) {
            showPreviewError(tr("Datenquelle angeben."));
            return;
        }
        Map<String, Object> values = new LinkedHashMap<>();
        for (LibraryParameter p : q.parameters()) {
            TextField field = testInputs.get(p.name());
            String raw = field == null ? "" : field.getText();
            if (raw == null || raw.isBlank()) {
                continue;
            }
            try {
                values.put(p.name(), p.type().parse(raw.strip(), LocalDate.now()));
            } catch (IllegalArgumentException e) {
                showPreviewError(tr("Testwert für %s: %s", p.name(), e.getMessage()));
                return;
            }
        }
        Map<String, Object> resolved;
        try {
            resolved = QueryArguments.resolve(q, Map.of(), values, LocalDate.now());
        } catch (IllegalArgumentException e) {
            showPreviewError(e.getMessage());
            return;
        }
        DataSourcesConfig ds;
        try {
            ds = testDataSources();
        } catch (ConfigException e) {
            showPreviewError(tr("Datenquellen fehlerhaft: %s", String.join("; ", e.problems())));
            return;
        }
        String sourceId = q.source();
        String text = q.sql();
        Task<QueryResult> task = new Task<>() {
            @Override
            protected QueryResult call() throws Exception {
                try (DataSources sources = new DataSources(ds, Connectors.factory(passwords))) {
                    return sources.preview(sourceId, text, resolved, PREVIEW_ROWS + 1);
                }
            }
        };
        long start = System.nanoTime();
        previewInfo.setText(tr("Abfrage läuft …"));
        previewInfo.getStyleClass().removeAll(Styles.DANGER, Styles.SUCCESS);
        task.setOnSucceeded(e -> showPreview(task.getValue(), (System.nanoTime() - start) / 1_000_000));
        task.setOnFailed(e -> showPreviewError(task.getException().getMessage()));
        executor.execute(task);
    }

    private void showPreview(QueryResult result, long ms) {
        lastResult = result;
        adoptColumns.setDisable(readOnly.get());
        preview.getColumns().clear();
        ValueFormatter formatter = new ValueFormatter();
        for (int i = 0; i < result.columns().size(); i++) {
            int index = i;
            TableColumn<List<Object>, String> col = new TableColumn<>(result.columns().get(i));
            col.setCellValueFactory(c -> new SimpleStringProperty(formatter.format(c.getValue().get(index))));
            col.setPrefWidth(130);
            preview.getColumns().add(col);
        }
        preview.setItems(FXCollections.observableArrayList(result.rows().stream().limit(PREVIEW_ROWS).toList()));
        previewInfo.setText((result.rowCount() > PREVIEW_ROWS
                ? tr("Mehr als %d Zeilen (die ersten %d angezeigt)", PREVIEW_ROWS, PREVIEW_ROWS)
                : result.rowCount() == 1 ? tr("1 Zeile") : tr("%d Zeilen", result.rowCount())) + " · " + ms + " ms");
        previewInfo.getStyleClass().removeAll(Styles.DANGER, Styles.SUCCESS);
        previewInfo.getStyleClass().add(Styles.SUCCESS);
    }

    private void showPreviewError(String message) {
        lastResult = null;
        adoptColumns.setDisable(true);
        preview.getColumns().clear();
        preview.getItems().clear();
        previewInfo.setText(message);
        previewInfo.getStyleClass().removeAll(Styles.DANGER, Styles.SUCCESS);
        previewInfo.getStyleClass().add(Styles.DANGER);
    }

    private void clearPreview() {
        lastResult = null;
        adoptColumns.setDisable(true);
        preview.getColumns().clear();
        preview.getItems().clear();
        previewInfo.setText("");
        previewInfo.getStyleClass().removeAll(Styles.DANGER, Styles.SUCCESS);
    }

    /** Datenquellen zum Ausprobieren: ungespeicherter Stand der Seite Datenquellen, sonst die Datei. */
    private DataSourcesConfig testDataSources() throws ConfigException {
        Optional<DataSourcesConfig> unsaved = unsavedDataSources.get();
        return unsaved.isPresent() ? unsaved.get() : workspace.loadDataSources();
    }

    private java.util.concurrent.Callable<List<TableInfo>> prepareTables(String id) {
        DataSourcesConfig all;
        try {
            all = testDataSources();
        } catch (ConfigException e) {
            throw new IllegalStateException(tr("Datenquellen fehlerhaft: %s", String.join("; ", e.problems())), e);
        }
        var ds = all.find(id)
                .orElseThrow(() -> new IllegalStateException(tr("Datenquelle '%s' ist nicht definiert", id)));
        Path root = workspace.root();
        return () -> {
            try (DataSourceConnector connector = Connectors.create(ds.resolvedAgainst(root), passwords)) {
                return connector.tables(500);
            }
        };
    }

    // --- Meldungen -----------------------------------------------------------------------------

    private void showBanner(String text, String style) {
        banner.setText(text);
        banner.getStyleClass().setAll("label", "result-banner", style.equals(Styles.SUCCESS) ? "banner-success"
                : style.equals(Styles.WARNING) ? "banner-warning" : "banner-danger");
        banner.setVisible(true);
        banner.setManaged(true);
    }

    private void hideBanner() {
        banner.setVisible(false);
        banner.setManaged(false);
    }
}
