package com.pptupdater.ui;

import static com.pptupdater.core.i18n.I18n.tr;

import atlantafx.base.theme.Styles;
import atlantafx.base.theme.Tweaks;
import com.pptupdater.core.config.ConfigException;
import com.pptupdater.core.config.ConfigValidator;
import com.pptupdater.core.config.DataSourceConfig;
import com.pptupdater.core.config.DataSourcesConfig;
import com.pptupdater.core.config.FileSource;
import com.pptupdater.core.config.InlineTable;
import com.pptupdater.core.config.EndpointText;
import com.pptupdater.core.config.InlineText;
import com.pptupdater.core.config.RestSource;
import com.pptupdater.core.config.SourceType;
import com.pptupdater.core.data.Connectors;
import com.pptupdater.core.data.DataSourceConnector;
import com.pptupdater.core.secret.PasswordResolver;
import com.pptupdater.core.secret.SecretStore;
import com.pptupdater.core.secret.SecretStoreException;
import com.pptupdater.core.workspace.Workspace;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.stream.Collectors;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.feather.Feather;

/**
 * Seite „Datenquellen“ (F4, F6, F7): gemeinsame Datenquellen aller Präsentationen (JDBC-Verbindungen oder feste
 * Werte) anlegen, bearbeiten, löschen und testen. Änderungen werden erst mit „Speichern“ in {@code datasources.json}
 * geschrieben.
 */
final class DataSourcesView extends SplitPane implements UnsavedChanges, Refreshable, PageActions, RibbonPage {

    /** Bekannte Datenbanken mit URL-Vorlage. */
    enum DbType {
        POSTGRESQL("PostgreSQL", "jdbc:postgresql:", "jdbc:postgresql://server:5432/datenbank"),
        ORACLE("Oracle", "jdbc:oracle:", "jdbc:oracle:thin:@//server:1521/SERVICE"),
        SQLSERVER("SQL Server", "jdbc:sqlserver:", "jdbc:sqlserver://server:1433;databaseName=datenbank;encrypt=true"),
        MARIADB("MariaDB/MySQL", "jdbc:mariadb:", "jdbc:mariadb://server:3306/datenbank"),
        H2("H2", "jdbc:h2:", "jdbc:h2:mem:test"),
        OTHER("JDBC", "", "jdbc:");

        final String label;
        final String prefix;
        final String template;

        DbType(String label, String prefix, String template) {
            this.label = label;
            this.prefix = prefix;
            this.template = template;
        }

        static DbType of(String url) {
            for (DbType t : values()) {
                if (t != OTHER && url != null && url.startsWith(t.prefix)) {
                    return t;
                }
            }
            return OTHER;
        }
    }

    /** Arbeitskopie einer Datenquelle; {@code originalId} ist die gespeicherte ID (null = neu). */
    static final class Entry {
        final String originalId;
        DataSourceConfig config;

        Entry(String originalId, DataSourceConfig config) {
            this.originalId = originalId;
            this.config = config;
        }
    }

    private final Workspace workspace;
    private final Dialogs dialogs;
    private final Executor executor;
    private final PasswordResolver passwords;
    private final Toasts toasts;
    private final SecretStore store;

    private final ObservableList<Entry> entries = FXCollections.observableArrayList();
    private final ListView<Entry> list = new ListView<>(entries);
    private final BooleanProperty dirty = new SimpleBooleanProperty(false);
    private final Label banner = new Label();

    private final TextField id = new TextField();
    private final ComboBox<SourceType> type = new ComboBox<>(FXCollections.observableArrayList(SourceType.values()));
    private final TextArea tables = new TextArea();
    private final Label tablesStatus = new Label();
    /** Textform der festen Werte beim Anzeigen und die Tabellen dazu (unverändert übernehmen). */
    private String tablesShown = "";
    private java.util.Map<String, InlineTable> tablesOriginal = java.util.Map.of();
    /** Formularzeilen; {@code types} leer = gilt für alle Arten von Datenquellen. */
    private record FormRow(Node label, Node field, java.util.Set<SourceType> types) {
    }

    private final GridPane grid = new GridPane();
    private final List<FormRow> rows = new ArrayList<>();
    private final TextField description = new TextField();
    private final TextField url = new TextField();
    private final TextField user = new TextField();
    private final TextField passwordEnv = new TextField();
    private final Label passwordStatus = new Label();
    private final Button storePassword = new Button(tr("Passwort speichern …"), Icons.of(Feather.LOCK));
    private final Button removePassword = new Button(tr("Entfernen"), Icons.of(Feather.UNLOCK));
    private final TextField timeout = new TextField();
    private final TextField maxRows = new TextField();
    private final TextField maxConnections = new TextField();
    private final TextField file = new TextField();
    private final Button browse = new Button(tr("Durchsuchen …"), Icons.of(Feather.FOLDER));
    private final TextField delimiter = new TextField();
    private final TextField charset = new TextField();
    private final ComboBox<String> decimal = new ComboBox<>();
    private final TextField csvTable = new TextField();
    private final TextField baseUrl = new TextField();
    private final ComboBox<RestSource.Auth> auth = new ComboBox<>(
            FXCollections.observableArrayList(RestSource.Auth.values()));
    private final TextField authHeader = new TextField();
    private final TextField proxy = new TextField();
    private final TextArea endpoints = new TextArea();
    private final Label endpointsStatus = new Label();
    /** Textform der Endpunkte beim Anzeigen und die Endpunkte dazu (unverändert übernehmen). */
    private String endpointsShown = "";
    private java.util.Map<String, RestSource.RestEndpoint> endpointsOriginal = java.util.Map.of();
    private final Button testButton = new Button(tr("Verbindung testen"), Icons.of(Feather.ZAP));
    private final Label testResult = new Label();
    private final VBox form = new VBox(16);
    private final VBox empty = new VBox(8);
    private boolean updating;
    private final List<String> deletedIds = new ArrayList<>();

    // Menüband
    private final Button addButton = new Button();
    private final Button duplicateButton = new Button();
    private final Button deleteButton = new Button();
    private final Button saveButton = new Button();
    private final Button discardButton = new Button();
    private final javafx.beans.property.StringProperty selection = new javafx.beans.property.SimpleStringProperty("");
    private List<RibbonGroup> ribbonGroups;

    DataSourcesView(Workspace workspace, Dialogs dialogs, Executor executor, PasswordResolver passwords,
                    Toasts toasts) {
        this.toasts = toasts;
        this.workspace = workspace;
        this.dialogs = dialogs;
        this.executor = executor;
        this.passwords = passwords;
        this.store = passwords.store();
        getStyleClass().add("datasources-view");

        getItems().addAll(buildList(), buildDetail());
        setDividerPositions(0.27);
        ribbonGroups = buildRibbon();
        load();
    }

    // --- Menüband und Statusleiste ------------------------------------------------------------

    private List<RibbonGroup> buildRibbon() {
        RibbonGroup.large(addButton, tr("Neue Datenquelle"), Feather.PLUS_CIRCLE);
        RibbonGroup.tip(addButton, tr("Neue Datenquelle"), tr("Strg+N"), tr("Datenbankverbindung anlegen (PostgreSQL, Oracle oder"
                + " andere JDBC-Datenbank)."));
        RibbonGroup.small(duplicateButton, tr("Duplizieren"), Feather.COPY);
        RibbonGroup.tip(duplicateButton, tr("Duplizieren"), tr("Strg+D"), tr("Kopie der gewählten Datenquelle anlegen."));
        RibbonGroup.small(deleteButton, tr("Löschen"), Feather.TRASH_2);
        RibbonGroup.tip(deleteButton, tr("Löschen"), tr("Entf"), tr("Gewählte Datenquelle löschen (wird erst mit Speichern"
                + " wirksam)."));
        RibbonGroup.large(saveButton, tr("Speichern"), Feather.SAVE);
        saveButton.getStyleClass().add("primary");
        RibbonGroup.tip(saveButton, tr("Speichern"), tr("Strg+S"), tr("Datenquellen speichern; umbenannte IDs werden in allen"
                + " Präsentationen angepasst."));
        RibbonGroup.small(discardButton, tr("Verwerfen"), Feather.ROTATE_CCW);
        RibbonGroup.tip(discardButton, tr("Änderungen verwerfen"), null,
                tr("Zum zuletzt gespeicherten Stand zurückkehren."));
        Button test = RibbonGroup.large("ribbonTestConnection", tr("Verbindung testen"), Feather.ZAP, testButton::fire);
        test.disableProperty().bind(testButton.disabledProperty().or(list.getSelectionModel().selectedItemProperty()
                .isNull()));
        RibbonGroup.tip(test, tr("Verbindung testen"), null, tr("Mit der Datenbank verbinden und das Ergebnis anzeigen."));
        Button storeButton = RibbonGroup.small("ribbonStorePassword", tr("Passwort speichern"), Feather.LOCK,
                storePassword::fire);
        storeButton.disableProperty().bind(storePassword.disabledProperty().or(storePassword.visibleProperty().not())
                .or(list.getSelectionModel().selectedItemProperty().isNull()));
        storeButton.setVisible(store.isAvailable());
        storeButton.setManaged(store.isAvailable());
        RibbonGroup.tip(storeButton, tr("Passwort speichern"), null, tr("Passwort in der %s ablegen.", storeName()));
        return List.of(
                new RibbonGroup(tr("Datenquelle"), addButton, RibbonGroup.stack(duplicateButton, deleteButton)),
                new RibbonGroup(tr("Speichern"), saveButton, RibbonGroup.stack(discardButton)),
                new RibbonGroup(tr("Verbindung"), test, RibbonGroup.stack(storeButton)));
    }

    @Override
    public boolean createNew() {
        addButton.fire();
        return true;
    }

    @Override
    public boolean duplicateSelected() {
        if (duplicateButton.isDisabled()) {
            return false;
        }
        duplicateButton.fire();
        return true;
    }

    @Override
    public boolean deleteSelected() {
        if (deleteButton.isDisabled()) {
            return false;
        }
        deleteButton.fire();
        return true;
    }

    /** F2: ID-Feld markieren (Umbenennen passt beim Speichern die Verweise an). */
    @Override
    public boolean rename() {
        if (selected() == null) {
            return false;
        }
        id.requestFocus();
        id.selectAll();
        return true;
    }

    @Override
    public List<RibbonGroup> ribbonGroups() {
        return ribbonGroups;
    }

    @Override
    public javafx.beans.value.ObservableValue<String> status() {
        return javafx.beans.binding.Bindings.when(dirty).then(tr("Ungespeicherte Änderungen")).otherwise(StatusBar.ready());
    }

    @Override
    public javafx.beans.value.ObservableValue<String> detail() {
        return selection;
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
        return tr("Datenquellen");
    }

    /**
     * Ungespeicherter, gültiger Stand der Datenquellen, z. B. für „Abfrage testen“ in den Präsentationen; leer ohne
     * Änderungen oder solange die Eingaben ungültig sind.
     */
    Optional<DataSourcesConfig> unsavedConfig() {
        if (!dirty.get()) {
            return Optional.empty();
        }
        DataSourcesConfig config = new DataSourcesConfig(entries.stream().map(e -> e.config).toList()).withBaseDir(workspace.root());
        return new ConfigValidator().validate(config).isEmpty() ? Optional.of(config) : Optional.empty();
    }

    // --- Laden und Speichern ------------------------------------------------------------------

    /** Stand von datasources.json beim Laden, um fremde Änderungen zu erkennen. */
    private java.nio.file.attribute.FileTime loadedStamp;

    private void load() {
        loadedStamp = FileStamps.of(workspace.dataSourcesFile());
        String selected = list.getSelectionModel().getSelectedItem() != null
                ? list.getSelectionModel().getSelectedItem().config.id() : null;
        try {
            List<Entry> loaded = workspace.loadDataSources().datasources().stream()
                    .map(ds -> new Entry(ds.id(), ds)).toList();
            entries.setAll(loaded);
            hideBanner();
        } catch (ConfigException e) {
            entries.clear();
            showBanner(tr("datasources.json fehlerhaft: %s", String.join("; ", e.problems())), Styles.DANGER);
        }
        dirty.set(false);
        deletedIds.clear();
        entries.stream().filter(e -> e.config.id() != null && e.config.id().equals(selected)).findFirst()
                .or(() -> entries.stream().findFirst())
                .ifPresentOrElse(e -> list.getSelectionModel().select(e), () -> showForm(null));
    }

    @Override
    public boolean save() {
        if (!dirty.get()) {
            return false;
        }
        DataSourcesConfig config = new DataSourcesConfig(entries.stream().map(e -> e.config).toList()).withBaseDir(workspace.root());
        List<String> problems = new ConfigValidator().validate(config);
        if (!problems.isEmpty()) {
            showBanner(tr("Nicht gespeichert:\n%s", problems.stream().map(p -> "• " + p)
                    .collect(Collectors.joining("\n"))), Styles.DANGER);
            return false;
        }
        if (FileStamps.changedSince(workspace.dataSourcesFile(), loadedStamp)
                && !FileStamps.confirmOverwrite(dialogs, tr("Die Datei datasources.json"))) {
            return false;
        }
        try {
            int changed = 0;
            for (Entry e : entries) {
                if (e.originalId != null && !e.originalId.equals(e.config.id())) {
                    changed += workspace.renameDataSourceReferences(e.originalId, e.config.id());
                    moveSecret(e.originalId, e.config.id());
                }
            }
            workspace.saveDataSources(config);
            loadedStamp = FileStamps.of(workspace.dataSourcesFile());
            removeSecretsOfDeleted();
            String selected = selected() != null ? selected().config.id() : null;
            entries.setAll(entries.stream().map(e -> new Entry(e.config.id(), e.config)).toList());
            dirty.set(false);
            entries.stream().filter(e -> e.config.id().equals(selected)).findFirst()
                    .ifPresent(e -> list.getSelectionModel().select(e));
            hideBanner();
            toasts.success(changed > 0 ? tr("Gespeichert; Verweise in %d Präsentation(en) angepasst.", changed)
                    : tr("Gespeichert."));
            return true;
        } catch (IOException e) {
            showBanner(tr("Speichern fehlgeschlagen: %s", e.getMessage()), Styles.DANGER);
            return false;
        }
    }

    /** Gespeichertes Passwort zieht beim Umbenennen mit. */
    private void moveSecret(String oldId, String newId) {
        if (!store.isAvailable()) {
            return;
        }
        try {
            var secret = store.read(SecretStore.keyFor(oldId));
            if (secret.isPresent()) {
                store.write(SecretStore.keyFor(newId), null, secret.get());
                store.delete(SecretStore.keyFor(oldId));
            }
        } catch (SecretStoreException e) {
            showBanner(tr("Passwort nicht übertragen: %s", e.getMessage()), Styles.DANGER);
        }
    }

    /** Gespeicherte Passwörter gelöschter Datenquellen entfernen. */
    private void removeSecretsOfDeleted() {
        if (!store.isAvailable()) {
            return;
        }
        for (String id : deletedIds) {
            if (entries.stream().noneMatch(e -> id.equals(e.config.id()))) {
                try {
                    store.delete(SecretStore.keyFor(id));
                } catch (SecretStoreException e) {
                    // Eintrag bleibt; beeinträchtigt keinen Lauf
                }
            }
        }
        deletedIds.clear();
    }

    // --- Liste --------------------------------------------------------------------------------

    private Node buildList() {
        list.setId("dataSourceList");
        list.setPlaceholder(Ui.emptyHint(Feather.DATABASE, tr("Keine Datenquellen")));
        list.setCellFactory(v -> new EntryCell());
        list.getSelectionModel().selectedItemProperty().addListener((obs, old, sel) -> showForm(sel));

        Button add = addButton;
        add.setId("addDataSource");
        add.setOnAction(e -> add(new DataSourceConfig(uniqueId("datenquelle"), null, DbType.POSTGRESQL.template,
                null, null, null)));
        Button duplicate = duplicateButton;
        duplicate.setId("duplicateDataSource");
        duplicate.setOnAction(e -> {
            DataSourceConfig c = selected().config;
            add(c.withId(uniqueId(c.id() + "-kopie")));
        });
        Button delete = deleteButton;
        delete.setId("deleteDataSource");
        delete.setOnAction(e -> delete());
        duplicate.disableProperty().bind(list.getSelectionModel().selectedItemProperty().isNull());
        delete.disableProperty().bind(list.getSelectionModel().selectedItemProperty().isNull());

        var newItem = Ui.menuItem("menu-newDataSource", tr("Neue Datenquelle"), Feather.PLUS_CIRCLE, add::fire);
        var renameItem = Ui.menuItem("menu-renameDataSource", tr("Umbenennen"), Feather.EDIT_3, this::rename);
        var duplicateItem = Ui.menuItem("menu-duplicateDataSource", tr("Duplizieren"), Feather.COPY, duplicate::fire);
        var testItem = Ui.menuItem("menu-testConnection", tr("Verbindung testen"), Feather.ZAP, testButton::fire);
        var deleteItem = Ui.menuItem("menu-deleteDataSource", tr("Löschen"), Feather.TRASH_2, delete::fire);
        Ui.contextMenu(list, () -> {
            boolean none = selected() == null;
            renameItem.setDisable(none);
            duplicateItem.setDisable(none);
            testItem.setDisable(none || testButton.isDisabled());
            deleteItem.setDisable(none);
        }, newItem, new javafx.scene.control.SeparatorMenuItem(), renameItem, duplicateItem, testItem,
                new javafx.scene.control.SeparatorMenuItem(), deleteItem);
        list.addEventHandler(javafx.scene.input.KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == javafx.scene.input.KeyCode.DELETE && deleteSelected()) {
                e.consume();
            }
        });
        // F2 würde sonst von der Liste (Bearbeiten-Taste) verschluckt
        list.addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == javafx.scene.input.KeyCode.F2 && rename()) {
                e.consume();
            }
        });

        Label title = new Label(tr("Datenquellen"));
        title.getStyleClass().add(Styles.TITLE_4);
        VBox left = new VBox(10, title, list);
        left.getStyleClass().add("list-panel");
        left.setPadding(new Insets(24, 12, 24, 16));
        left.setMinWidth(200);
        left.setMaxWidth(340);
        VBox.setVgrow(list, Priority.ALWAYS);
        return left;
    }

    private void add(DataSourceConfig config) {
        Entry entry = new Entry(null, config);
        entries.add(entry);
        dirty.set(true);
        list.getSelectionModel().select(entry);
        id.requestFocus();
        id.selectAll();
    }

    private void delete() {
        Entry entry = selected();
        String usedId = entry.originalId != null ? entry.originalId : entry.config.id();
        List<String> usages;
        try {
            usages = workspace.usages(usedId);
        } catch (IOException e) {
            usages = List.of();
        }
        String text = usages.isEmpty()
                ? tr("Die Datenquelle wird von keiner Präsentation verwendet.")
                : tr("Verwendet von: %s.\nDiese Bindings schlagen danach fehl, bis eine andere Datenquelle eingetragen"
                        + " ist.", String.join(", ", usages));
        if (!dialogs.confirm(tr("Datenquelle '%s' löschen?", entry.config.id()), text, tr("Löschen"))) {
            return;
        }
        entries.remove(entry);
        if (entry.originalId != null) {
            deletedIds.add(entry.originalId);
        }
        dirty.set(true);
    }

    private Entry selected() {
        return list.getSelectionModel().getSelectedItem();
    }

    private String uniqueId(String base) {
        String candidate = base;
        for (int i = 2; containsId(candidate); i++) {
            candidate = base + "-" + i;
        }
        return candidate;
    }

    private boolean containsId(String candidate) {
        return entries.stream().anyMatch(e -> candidate.equals(e.config.id()));
    }

    // --- Formular -----------------------------------------------------------------------------

    private Node buildDetail() {
        Label title = new Label(tr("Datenquelle"));
        Label intro = new Label(store.isAvailable()
                ? tr("Datenquellen (Datenbanken, Excel- und CSV-Dateien, REST-Schnittstellen oder feste Werte) gelten für alle Präsentationen. Passwörter stehen nie in der "
                        + "Konfiguration, sondern in der %s oder in einer Umgebungsvariable.", storeName())
                : tr("Datenquellen (Datenbanken, Excel- und CSV-Dateien, REST-Schnittstellen oder feste Werte) gelten für alle Präsentationen. Passwörter stehen nie in der "
                        + "Konfiguration, sondern in einer Umgebungsvariable."));
        intro.setWrapText(true);
        intro.getStyleClass().add(Styles.TEXT_MUTED);
        intro.setMinHeight(javafx.scene.layout.Region.USE_PREF_SIZE);

        Button save = saveButton;
        save.setId("saveDataSources");
        save.disableProperty().bind(dirty.not());
        save.setOnAction(e -> save());
        Button discard = discardButton;
        discard.setId("discardDataSources");
        discard.disableProperty().bind(dirty.not());
        discard.setOnAction(e -> load());
        Label unsaved = new Label(tr("Ungespeicherte Änderungen"));
        unsaved.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.WARNING);
        unsaved.visibleProperty().bind(dirty);
        unsaved.managedProperty().bind(dirty);
        HBox header = Ui.pageHeader(title, new VBox(2, intro, unsaved));

        banner.setId("dataSourcesBanner");
        Ui.wrap(banner);
        banner.setMaxWidth(Double.MAX_VALUE);
        hideBanner();

        grid.setHgap(12);
        grid.setVgap(10);
        grid.getColumnConstraints().addAll(new ColumnConstraints(190), new ColumnConstraints(200, 420, 640));
        id.setId("ds-id");
        description.setId("ds-description");
        url.setId("ds-url");
        user.setId("ds-user");
        passwordEnv.setId("ds-passwordEnv");
        passwordEnv.setPromptText(tr("z. B. %s", "PPT_FONDSDATEN_PASSWORD"));
        timeout.setId("ds-timeout");
        timeout.setPromptText(tr("Standard: %s", DataSourceConfig.DEFAULT_QUERY_TIMEOUT_SECONDS));
        timeout.setTextFormatter(new TextFormatter<String>(c -> c.getControlNewText().matches("\\d{0,5}") ? c : null));
        timeout.setMaxWidth(120);
        maxRows.setId("ds-maxRows");
        maxRows.setPromptText(tr("Standard: %s", String.format(java.util.Locale.GERMANY, "%,d",
                DataSourceConfig.DEFAULT_MAX_ROWS)));
        maxRows.setTextFormatter(new TextFormatter<String>(c -> c.getControlNewText().matches("\\d{0,9}") ? c : null));
        maxRows.setMaxWidth(160);
        maxConnections.setId("ds-maxConnections");
        maxConnections.setPromptText(tr("Standard: %s", DataSourceConfig.DEFAULT_MAX_CONNECTIONS));
        maxConnections.setTextFormatter(new TextFormatter<String>(c -> c.getControlNewText().matches("\\d{0,2}") ? c
                : null));
        maxConnections.setMaxWidth(120);
        maxConnections.setTooltip(new Tooltip(tr("So viele Abfragen laufen gleichzeitig; 1 = nacheinander. H2 im "
                + "Speicher und Adressen mit INIT nutzen immer nur eine Verbindung.")));

        MenuButton templates = new MenuButton(tr("Vorlage"));
        templates.setId("urlTemplates");
        for (DbType t : DbType.values()) {
            if (t != DbType.OTHER) {
                MenuItem item = new MenuItem(t.label + ": " + t.template);
                item.setOnAction(e -> url.setText(t.template));
                templates.getItems().add(item);
            }
        }
        HBox urlRow = new HBox(8, url, templates);
        HBox.setHgrow(url, Priority.ALWAYS);
        passwordStatus.setId("passwordStatus");
        passwordStatus.setWrapText(true);
        passwordStatus.getStyleClass().add(Styles.TEXT_SMALL);

        type.setId("ds-type");
        type.setConverter(new javafx.util.StringConverter<>() {
            @Override
            public String toString(SourceType t) {
                return t == null ? "" : t.label();
            }

            @Override
            public SourceType fromString(String text) {
                return null;
            }
        });
        type.valueProperty().addListener((obs, old, value) -> {
            showTypeRows(value);
            formChanged();
        });
        tables.setId("ds-tables");
        tables.getStyleClass().add("monospace");
        tables.setPrefRowCount(10);
        tables.setMinHeight(200);
        tables.setPromptText("[ziele]\nfonds;ziel\nA;5,0\nB;4,2");
        tablesStatus.setId("tablesStatus");
        tablesStatus.setWrapText(true);
        tablesStatus.getStyleClass().add(Styles.TEXT_SMALL);
        tablesStatus.setMinHeight(Region.USE_PREF_SIZE);

        var jdbc = java.util.EnumSet.of(SourceType.JDBC);
        row(label("ID", id), id);
        row(label(tr("Beschreibung"), description), description);
        row(label(tr("Typ"), type), type);
        row(label(tr("JDBC-URL"), url), urlRow, jdbc);
        row(label(tr("Feste Werte"), tables), new VBox(4, tables, tablesStatus), java.util.EnumSet.of(SourceType.INLINE));
        file.setId("ds-file");
        file.setPromptText(tr("z. B. %s", "daten/planung.xlsx"));
        browse.setId("browseFile");
        browse.setOnAction(e -> browseFile());
        HBox fileRow = new HBox(8, file, browse);
        HBox.setHgrow(file, Priority.ALWAYS);
        Label fileHint = new Label(tr("Relativ zum Arbeitsverzeichnis oder absolut. Excel: je Blatt und je Excel-Tabelle"
                + " eine Tabelle, z. B. SELECT * FROM blatt1."));
        fileHint.setWrapText(true);
        fileHint.setMinHeight(Region.USE_PREF_SIZE);
        fileHint.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
        var files = java.util.EnumSet.of(SourceType.EXCEL, SourceType.CSV);
        var csv = java.util.EnumSet.of(SourceType.CSV);
        row(label(tr("Datei"), file), new VBox(4, fileRow, fileHint), files);
        delimiter.setId("ds-delimiter");
        delimiter.setPromptText(tr("automatisch"));
        delimiter.setMaxWidth(120);
        charset.setId("ds-charset");
        charset.setPromptText(tr("UTF-8, sonst windows-1252"));
        charset.setMaxWidth(220);
        decimal.setId("ds-decimal");
        decimal.getItems().setAll(tr("automatisch"), tr("Komma (1.234,5)"), tr("Punkt (1,234.5)"));
        decimal.getSelectionModel().selectFirst();
        decimal.valueProperty().addListener((obs, old, value) -> formChanged());
        csvTable.setId("ds-table");
        csvTable.setPromptText(tr("Dateiname ohne Endung"));
        csvTable.setMaxWidth(220);
        row(label(tr("Trennzeichen"), delimiter), delimiter, csv);
        row(label(tr("Zeichensatz"), charset), charset, csv);
        row(label(tr("Dezimalzeichen"), decimal), decimal, csv);
        row(label(tr("Tabellenname"), csvTable), csvTable, csv);
        var rest = java.util.EnumSet.of(SourceType.REST);
        var login = java.util.EnumSet.of(SourceType.JDBC, SourceType.REST);
        baseUrl.setId("ds-baseUrl");
        baseUrl.setPromptText(tr("z. B. %s", "https://intern.example/api/v1"));
        auth.setId("ds-auth");
        auth.setConverter(new javafx.util.StringConverter<>() {
            @Override
            public String toString(RestSource.Auth a) {
                return a == null ? "" : switch (a) {
                    case NONE -> tr("Keine");
                    case BASIC -> tr("Benutzer und Passwort (Basic)");
                    case BEARER -> tr("Token (Bearer)");
                    case HEADER -> tr("Token in eigener Kopfzeile");
                };
            }

            @Override
            public RestSource.Auth fromString(String text) {
                return null;
            }
        });
        auth.getSelectionModel().selectFirst();
        auth.valueProperty().addListener((obs, old, value) -> {
            authHeader.setDisable(value != RestSource.Auth.HEADER);
            formChanged();
        });
        authHeader.setId("ds-authHeader");
        authHeader.setPromptText(tr("z. B. %s", "X-API-Key"));
        authHeader.setMaxWidth(220);
        authHeader.setDisable(true);
        proxy.setId("ds-proxy");
        proxy.setPromptText(tr("Systemeinstellung"));
        proxy.setMaxWidth(320);
        proxy.setTooltip(new javafx.scene.control.Tooltip(tr("Leer: Proxy aus den Windows-Einstellungen; %s: ohne"
                + " Proxy; sonst Rechner:Port, z. B. %s", RestSource.PROXY_NONE, "proxy.firma.local:8080")));
        endpoints.setId("ds-endpoints");
        endpoints.getStyleClass().add("monospace");
        endpoints.setPrefRowCount(5);
        endpoints.setMinHeight(120);
        endpoints.setPromptText("kpis = /funds/:fundId/kpis?asOf=:stichtag | data.items\nfonds = /funds");
        endpoints.textProperty().addListener((obs, old, value) -> formChanged());
        endpointsStatus.setId("endpointsStatus");
        endpointsStatus.setWrapText(true);
        endpointsStatus.setMinHeight(Region.USE_PREF_SIZE);
        endpointsStatus.getStyleClass().add(Styles.TEXT_SMALL);
        row(label(tr("Adresse"), baseUrl), baseUrl, rest);
        row(label(tr("Endpunkte"), endpoints), new VBox(4, endpoints, endpointsStatus), rest);
        row(label(tr("Anmeldung"), auth), auth, rest);
        row(label(tr("Kopfzeile"), authHeader), authHeader, rest);
        row(label(tr("Proxy"), proxy), proxy, rest);
        row(label(tr("Benutzer"), user), user, login);
        storePassword.setId("storePassword");
        storePassword.setOnAction(e -> storePassword());
        removePassword.setId("removePassword");
        removePassword.setOnAction(e -> removePassword());
        HBox storeButtons = new HBox(8, storePassword, removePassword);
        if (store.isAvailable()) {
            // Hauptweg: Passwortspeicher; Umgebungsvariable als Alternative (hat Vorrang, wenn eingetragen)
            row(label(tr("Passwort"), storePassword), new VBox(4, storeButtons, passwordStatus), login);
            row(label(tr("oder aus Umgebungsvariable"), passwordEnv), passwordEnv, login);
        } else {
            row(label(tr("Passwort aus Umgebungsvariable"), passwordEnv), new VBox(4, passwordEnv, passwordStatus), login);
        }
        row(label(tr("Abfrage-Timeout (Sekunden)"), timeout), timeout);
        row(label(tr("Höchstzahl Zeilen je Abfrage"), maxRows), maxRows);
        row(label(tr("Gleichzeitige Verbindungen"), maxConnections), maxConnections, jdbc);
        showTypeRows(SourceType.JDBC);

        testButton.setId("testConnection");
        testButton.setOnAction(e -> testConnection());
        testResult.setId("testResult");
        testResult.setWrapText(true);
        HBox test = new HBox(12, testButton, testResult);
        test.setAlignment(Pos.CENTER_LEFT);

        Label idHint = new Label(tr("Bindings verweisen über die ID auf die Datenquelle. Wird sie umbenannt, passt "
                + "Speichern die Verweise in allen Präsentationen an."));
        idHint.setWrapText(true);
        idHint.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);

        Label formTitle = new Label(tr("Verbindung"));
        formTitle.getStyleClass().add("card-title");
        form.getChildren().setAll(formTitle, grid, idHint, test);
        form.getStyleClass().add("card");
        Button create = new Button(tr("Datenquelle anlegen"), Icons.of(Feather.PLUS));
        create.setId("emptyAddDataSource");
        create.setOnAction(e -> add(new DataSourceConfig(uniqueId("datenquelle"), null, DbType.POSTGRESQL.template,
                null, null, null)));
        empty.getChildren().setAll(Ui.emptyState(Feather.DATABASE, tr("Noch keine Datenquelle"),
                tr("Eine Datenbankverbindung (PostgreSQL, Oracle oder andere JDBC-Datenbank) anlegen. Sie steht danach"
                        + " allen Präsentationen zur Verfügung."), create));

        for (TextField field : List.of(id, description, url, user, passwordEnv, timeout, maxRows, maxConnections, file,
                delimiter, charset, csvTable, baseUrl, authHeader, proxy)) {
            field.textProperty().addListener((obs, old, value) -> formChanged());
        }
        tables.textProperty().addListener((obs, old, value) -> formChanged());

        VBox page = new VBox(16, header, banner, form, empty);
        page.getStyleClass().addAll("page", "content-area");
        ScrollPane scroll = new ScrollPane(page);
        scroll.setFitToWidth(true);
        scroll.setFitToHeight(true);
        scroll.getStyleClass().addAll("content-area", Tweaks.EDGE_TO_EDGE);
        return scroll;
    }

    private void row(Node label, Node field) {
        rows.add(new FormRow(label, field, java.util.Set.of()));
    }

    private void row(Node label, Node field, java.util.Set<SourceType> types) {
        rows.add(new FormRow(label, field, types));
    }

    /** Zeigt nur die Formularzeilen, die für den Typ gelten (ohne Lücken für ausgeblendete Zeilen). */
    private void showTypeRows(SourceType value) {
        SourceType t = value == null ? SourceType.JDBC : value;
        grid.getChildren().clear();
        int index = 0;
        for (FormRow r : rows) {
            if (r.types().isEmpty() || r.types().contains(t)) {
                grid.addRow(index++, r.label(), r.field());
            }
        }
    }

    private static Label label(String text, Node field) {
        Label label = new Label(text);
        label.setLabelFor(field);
        label.setWrapText(true);
        return label;
    }

    private void showForm(Entry entry) {
        selection.set(entry == null ? "" : entry.config.id());
        form.setVisible(entry != null);
        form.setManaged(entry != null);
        empty.setVisible(entry == null);
        empty.setManaged(entry == null);
        testResult.setText("");
        if (entry == null) {
            return;
        }
        updating = true;
        DataSourceConfig c = entry.config;
        id.setText(c.id());
        description.setText(c.description());
        type.setValue(c.effectiveType());
        FileSource f = c.file() == null ? FileSource.of(null) : c.file();
        file.setText(f.path());
        delimiter.setText(f.delimiter());
        charset.setText(f.charset());
        decimal.getSelectionModel().select(f.decimalComma() == null ? 0 : f.decimalComma() ? 1 : 2);
        csvTable.setText(f.table());
        RestSource r = c.rest() == null ? new RestSource(null, null, null, null) : c.rest();
        baseUrl.setText(r.baseUrl());
        auth.setValue(r.effectiveAuth());
        authHeader.setText(r.authHeader());
        proxy.setText(r.proxy());
        endpointsOriginal = r.endpoints();
        endpointsShown = EndpointText.format(r.endpoints());
        endpoints.setText(endpointsShown);
        showEndpointsStatus(List.of());
        tablesOriginal = c.tables();
        tablesShown = InlineText.format(c.tables(), !com.pptupdater.core.i18n.I18n.english());
        tables.setText(tablesShown);
        showTablesStatus(List.of());
        url.setText(c.jdbcUrl());
        user.setText(c.user());
        passwordEnv.setText(c.passwordEnv());
        timeout.setText(c.queryTimeoutSeconds() == null ? "" : c.queryTimeoutSeconds().toString());
        maxRows.setText(c.maxRows() == null ? "" : c.maxRows().toString());
        maxConnections.setText(c.maxConnections() == null ? "" : c.maxConnections().toString());
        updating = false;
        updatePasswordStatus();
    }

    /** Überträgt die Eingaben in die Arbeitskopie. */
    private void formChanged() {
        updatePasswordStatus();
        Entry entry = selected();
        if (updating || entry == null) {
            return;
        }
        DataSourceConfig updated = fromForm();
        if (!updated.equals(entry.config)) {
            entry.config = updated;
            dirty.set(true);
            list.refresh();
        }
    }

    private DataSourceConfig fromForm() {
        SourceType t = type.getValue() == null ? SourceType.JDBC : type.getValue();
        if (t == SourceType.INLINE) {
            return new DataSourceConfig(blankToNull(id.getText()), blankToNull(description.getText()), null, null,
                    null, number(timeout), number(maxRows), null, SourceType.INLINE, inlineTables(), null, null);
        }
        if (t == SourceType.REST) {
            RestSource.Auth a = auth.getValue() == null ? RestSource.Auth.NONE : auth.getValue();
            RestSource r = new RestSource(blankToNull(baseUrl.getText()), a == RestSource.Auth.NONE ? null : a,
                    a == RestSource.Auth.HEADER ? blankToNull(authHeader.getText()) : null, restEndpoints(),
                    blankToNull(proxy.getText()));
            return new DataSourceConfig(blankToNull(id.getText()), blankToNull(description.getText()), null,
                    blankToNull(user.getText()), blankToNull(passwordEnv.getText()), number(timeout), number(maxRows),
                    null, SourceType.REST, null, null, r);
        }
        if (t == SourceType.EXCEL || t == SourceType.CSV) {
            int d = decimal.getSelectionModel().getSelectedIndex();
            FileSource f = t == SourceType.EXCEL ? FileSource.of(blankToNull(file.getText()))
                    : new FileSource(blankToNull(file.getText()), blankToNull(delimiter.getText()),
                            blankToNull(charset.getText()), d <= 0 ? null : d == 1, blankToNull(csvTable.getText()));
            return new DataSourceConfig(blankToNull(id.getText()), blankToNull(description.getText()), null, null,
                    null, number(timeout), number(maxRows), null, t, null, f, null);
        }
        return new DataSourceConfig(blankToNull(id.getText()), blankToNull(description.getText()),
                blankToNull(url.getText()), blankToNull(user.getText()), blankToNull(passwordEnv.getText()),
                number(timeout), number(maxRows), number(maxConnections));
    }

    /** Datei wählen; liegt sie im Arbeitsverzeichnis, wird der Pfad relativ gespeichert. */
    private void browseFile() {
        boolean excel = type.getValue() == SourceType.EXCEL;
        var chosen = excel
                ? dialogs.chooseFile(tr("Excel-Datei wählen"), tr("Excel-Dateien"), "*.xlsx", "*.xlsm", "*.xls")
                : dialogs.chooseFile(tr("CSV-Datei wählen"), tr("CSV- und Textdateien"), "*.csv", "*.txt", "*.tsv");
        chosen.ifPresent(path -> {
            java.nio.file.Path root = workspace.root().toAbsolutePath().normalize();
            java.nio.file.Path abs = path.toAbsolutePath().normalize();
            file.setText(abs.startsWith(root) ? root.relativize(abs).toString().replace('\\', '/') : abs.toString());
        });
    }

    /** Feste Werte aus dem Textfeld; unveränderter Text behält die gespeicherten Werte. */
    private java.util.Map<String, InlineTable> inlineTables() {
        String text = tables.getText() == null ? "" : tables.getText();
        if (text.equals(tablesShown)) {
            showTablesStatus(List.of());
            return tablesOriginal;
        }
        InlineText.Parsed parsed = InlineText.parse(text);
        showTablesStatus(parsed.problems());
        return parsed.tables();
    }

    /** Endpunkte aus dem Textfeld; unveränderter Text behält die gespeicherten Endpunkte. */
    private java.util.Map<String, RestSource.RestEndpoint> restEndpoints() {
        String text = endpoints.getText() == null ? "" : endpoints.getText();
        if (text.equals(endpointsShown)) {
            showEndpointsStatus(List.of());
            return endpointsOriginal;
        }
        EndpointText.Parsed parsed = EndpointText.parse(text);
        showEndpointsStatus(parsed.problems());
        return parsed.endpoints();
    }

    private void showEndpointsStatus(List<String> problems) {
        endpointsStatus.getStyleClass().removeAll(Styles.DANGER, Styles.TEXT_MUTED);
        if (problems.isEmpty()) {
            endpointsStatus.setText(tr("Je Zeile name = pfad | zeilen; der Name ist die Tabelle in Abfragen, :parameter"
                    + " im Pfad werden beim Lauf eingesetzt, | zeilen (z. B. data.items) ist optional."));
            endpointsStatus.getStyleClass().add(Styles.TEXT_MUTED);
        } else {
            endpointsStatus.setText(String.join("\n", problems));
            endpointsStatus.getStyleClass().add(Styles.DANGER);
        }
    }

    private void showTablesStatus(List<String> problems) {
        tablesStatus.getStyleClass().removeAll(Styles.DANGER, Styles.TEXT_MUTED);
        if (problems.isEmpty()) {
            tablesStatus.setText(tr("Je Tabelle [Name], darunter die Spaltennamen und die Zeilen; Werte durch ;"
                    + " getrennt. Abfragen wie bei einer Datenbank, z. B. SELECT * FROM ziele."));
            tablesStatus.getStyleClass().add(Styles.TEXT_MUTED);
        } else {
            tablesStatus.setText(String.join("\n", problems));
            tablesStatus.getStyleClass().add(Styles.DANGER);
        }
    }

    private static Integer number(TextField field) {
        return field.getText() == null || field.getText().isBlank() ? null : Integer.valueOf(field.getText());
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }

    private void updatePasswordStatus() {
        String name = blankToNull(passwordEnv.getText());
        passwordStatus.getStyleClass().removeAll(Styles.SUCCESS, Styles.WARNING, Styles.TEXT_MUTED);
        boolean stored = storedPassword();
        removePassword.setDisable(!stored || name != null);
        storePassword.setDisable(name != null || blankToNull(id.getText()) == null);
        if (name == null && stored) {
            passwordStatus.setText(tr("Passwort ist in der %s gespeichert (%s).", storeName(),
                    SecretStore.keyFor(blankToNull(id.getText()))));
            passwordStatus.getStyleClass().add(Styles.SUCCESS);
        } else if (name == null) {
            passwordStatus.setText(store.isAvailable()
                    ? tr("Kein Passwort gespeichert: Anmeldung ohne Passwort (z. B. Windows-Anmeldung oder Demo).")
                    : tr("Ohne Passwort (z. B. Windows-Anmeldung oder Demo)."));
            passwordStatus.getStyleClass().add(Styles.TEXT_MUTED);
        } else if (passwords.environment().apply(name) != null) {
            passwordStatus.setText(tr("Umgebungsvariable ist gesetzt."));
            passwordStatus.getStyleClass().add(Styles.SUCCESS);
        } else {
            passwordStatus.setText(tr("Umgebungsvariable ist nicht gesetzt. Unter Windows: setx %s \"Passwort\" in einer"
                    + " Eingabeaufforderung ausführen und die App neu starten.", name));
            passwordStatus.getStyleClass().add(Styles.WARNING);
        }
    }

    /** Name des Passwortspeichers; der Windows-Speicher heißt im Englischen „Windows Credential Manager“. */
    private String storeName() {
        String name = store.description();
        return "Windows-Anmeldeinformationsverwaltung".equals(name) ? tr("Windows-Anmeldeinformationsverwaltung")
                : name;
    }

    private boolean storedPassword() {
        String current = blankToNull(id.getText());
        if (!store.isAvailable() || current == null) {
            return false;
        }
        try {
            return store.read(SecretStore.keyFor(current)).isPresent();
        } catch (SecretStoreException e) {
            return false;
        }
    }

    private void storePassword() {
        String current = blankToNull(id.getText());
        dialogs.askPassword(tr("Passwort für Datenquelle '%s' speichern", current),
                tr("Das Passwort wird verschlüsselt in der %s des angemeldeten Benutzers"
                        + " gespeichert, nicht in der Konfiguration.", storeName())).ifPresent(secret -> {
                            try {
                                store.write(SecretStore.keyFor(current), blankToNull(user.getText()), secret);
                                updatePasswordStatus();
                                toasts.success(tr("Passwort für '%s' gespeichert.", current));
                            } catch (SecretStoreException e) {
                                showBanner(e.getMessage(), Styles.DANGER);
                            }
                        });
    }

    private void removePassword() {
        String current = blankToNull(id.getText());
        if (!dialogs.confirm(tr("Passwort für Datenquelle '%s' entfernen?", current),
                tr("Der Eintrag %s wird aus der %s gelöscht.", SecretStore.keyFor(current), storeName()),
                tr("Entfernen"))) {
            return;
        }
        try {
            store.delete(SecretStore.keyFor(current));
            updatePasswordStatus();
        } catch (SecretStoreException e) {
            showBanner(e.getMessage(), Styles.DANGER);
        }
    }

    private void testConnection() {
        DataSourceConfig config = fromForm();
        if (config.effectiveType() == SourceType.JDBC && config.jdbcUrl() == null) {
            showTestResult(tr("JDBC-URL fehlt."), false);
            return;
        }
        DataSourceConfig named = config.id() == null ? config.withId("test") : config;
        Task<String> task = new Task<>() {
            @Override
            protected String call() throws Exception {
                long start = System.nanoTime();
                try (DataSourceConnector connector = Connectors.create(named.resolvedAgainst(workspace.root()),
                        passwords)) {
                    String product = connector.testConnection();
                    return product + " (" + (System.nanoTime() - start) / 1_000_000 + " ms)";
                }
            }
        };
        testButton.setDisable(true);
        testResult.setText(tr("Verbinde …"));
        testResult.getStyleClass().removeAll(Styles.SUCCESS, Styles.DANGER);
        task.setOnSucceeded(e -> {
            testButton.setDisable(false);
            showTestResult(tr("Verbunden: %s", task.getValue()), true);
        });
        task.setOnFailed(e -> {
            testButton.setDisable(false);
            showTestResult(task.getException().getMessage(), false);
        });
        executor.execute(task);
    }

    private void showTestResult(String text, boolean ok) {
        testResult.setText(text);
        testResult.setGraphic(Icons.of(ok ? Feather.CHECK_CIRCLE : Feather.X_CIRCLE));
        testResult.getStyleClass().removeAll(Styles.SUCCESS, Styles.DANGER);
        testResult.getStyleClass().add(ok ? Styles.SUCCESS : Styles.DANGER);
        testResult.getGraphic().getStyleClass().add(ok ? Styles.SUCCESS : Styles.DANGER);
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

    /** Liste: ID, darunter Datenbanktyp und Beschreibung. */
    private static final class EntryCell extends ListCell<Entry> {

        EntryCell() {
            setPrefWidth(0);
        }

        @Override
        protected void updateItem(Entry item, boolean empty) {
            super.updateItem(item, empty);
            if (empty || item == null) {
                setText(null);
                setGraphic(null);
                return;
            }
            DataSourceConfig c = item.config;
            Label name = new Label(c.id() == null ? tr("(ohne ID)") : c.id());
            boolean jdbc = c.effectiveType() == SourceType.JDBC;
            String type = jdbc ? DbType.of(c.jdbcUrl()).label : c.effectiveType().label();
            Label sub = new Label(c.description() == null ? type : type + " · " + c.description());
            sub.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
            Feather icon = switch (c.effectiveType()) {
                case JDBC -> Feather.DATABASE;
                case INLINE -> Feather.GRID;
                case EXCEL, CSV -> Feather.FILE_TEXT;
                case REST -> Feather.GLOBE;
            };
            HBox row = new HBox(10, Icons.of(icon), new VBox(2, name, sub));
            row.setAlignment(Pos.CENTER_LEFT);
            setText(null);
            setGraphic(row);
        }
    }
}
