package com.pptupdater.ui;

import static com.pptupdater.core.i18n.I18n.tr;

import atlantafx.base.theme.Styles;
import com.pptupdater.core.config.ParameterType;
import com.pptupdater.core.data.TableInfo;
import com.pptupdater.core.library.LibraryParameter;
import com.pptupdater.core.library.LibraryQuery;
import com.pptupdater.core.library.LocalizedText;
import com.pptupdater.core.library.QueryArguments;
import com.pptupdater.core.library.QueryLibrary;
import com.pptupdater.core.sql.NamedParameterSql;
import com.pptupdater.core.workspace.Workspace;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.feather.Feather;

/**
 * Abfrage eines Bindings, einer Prüfregel oder des Serienlaufs: Umschalter „Abfrage hier“ / „Abfrage aus Datei“ /
 * „Aus Bibliothek“, Dateiauswahl (Pfad relativ zur Konfiguration), SQL-Editor mit Autovervollständigung und großem
 * Editorfenster.
 *
 * <p>Wie im Modell bleiben alle Angaben erhalten: {@link #query()} ist die direkt eingegebene Abfrage,
 * {@link #queryFile()} der Pfad der Datei (nur im Dateimodus), {@link #libraryQuery()} die Bibliotheks-Abfrage mit
 * {@link #arguments()} (nur im Bibliotheksmodus). Mit Datei zeigt der Editor deren Inhalt; Änderungen landen in
 * {@link QueryFiles} und werden beim Speichern der Präsentation geschrieben. Bibliotheks-Abfragen zeigt der Editor
 * nur an; sie werden in der Bibliothek gepflegt.
 */
final class QuerySourceEditor extends VBox {

    /** Umgebung: Präsentation, Dialoge, Rückgängig-Schritte. */
    interface Host {
        QueryFiles files();

        Dialogs dialogs();

        AppSettings settings();

        SchemaCache schema();

        /** Parameter der Präsentation mit Typ (Autovervollständigung, Zuordnung zur Bibliotheks-Abfrage). */
        Map<String, ParameterType> parameterTypes();

        /** Parameter der Präsentation für die Autovervollständigung. */
        default Collection<String> parameters() {
            return parameterTypes().keySet();
        }

        /** Abfrage-Bibliothek; {@link QueryLibrary#EMPTY}, wenn keine geladen werden kann. */
        QueryLibrary library();

        /** Aktuellen Stand als Rückgängig-Schritt festhalten. */
        void commitStep();

        /** Inhalt einer Abfrage-Datei geändert (ungespeichert). */
        void fileEdited();

        /** „In Bibliothek öffnen“: Seite Bibliothek mit der Abfrage zeigen. */
        default void openInLibrary(String ref) {
        }
    }

    private final Host host;
    private final Supplier<String> sourceId;
    private final Supplier<String> suggestedName;
    private final String heightKey;
    private final ToggleGroup modes = new ToggleGroup();
    private final ToggleButton inlineMode = new ToggleButton(tr("Direkt"));
    private final ToggleButton fileMode = new ToggleButton(tr("Aus Datei"));
    private final ToggleButton libraryMode = new ToggleButton(tr("Aus Bibliothek"));
    private final TextField fileField = new TextField();
    private final Button browse = new Button(tr("Durchsuchen …"), Icons.of(Feather.FOLDER));
    private final Button newFile = new Button(tr("Neue Datei …"), Icons.of(Feather.FILE_PLUS));
    private final HBox fileRow;
    private final Label hint = new Label();
    private final SqlEditor editor = new SqlEditor();
    private final Button expand = new Button(null, Icons.of(Feather.MAXIMIZE_2));
    private final Button toLibrary = new Button(tr("In Bibliothek übernehmen …"), Icons.of(Feather.BOOK));
    private final TextField libraryField = new TextField();
    private final Button pick = new Button(tr("Auswählen …"), Icons.of(Feather.BOOK_OPEN));
    private final HBox libraryRow;
    private final Button openInLibrary = new Button(tr("In Bibliothek öffnen"), Icons.of(Feather.EXTERNAL_LINK));
    private final Label libraryInfo = new Label();
    private final GridPane argumentsGrid = new GridPane();
    private Runnable onChange = () -> { };
    private boolean loading;

    /** Woher die Abfrage kommt. */
    enum Mode { INLINE, FILE, LIBRARY }

    private Mode mode = Mode.INLINE;
    private String inlineQuery = "";
    private String path = "";
    private String libraryRef = "";
    private final Map<String, String> arguments = new LinkedHashMap<>();

    /**
     * @param id            ID des SQL-Editors; die übrigen IDs hängen daran an ({@code File}, {@code FileHint},
     *                      {@code Mode}, {@code ModeInline}, {@code ModeFile}, {@code ModeLibrary},
     *                      {@code FileBrowse}, {@code FileNew}, {@code Expand}, {@code Library},
     *                      {@code LibraryPick}, {@code LibraryInfo}, {@code Arguments}, {@code Arg-<parameter>},
     *                      {@code LibraryOpen}, {@code ToLibrary})
     * @param rows          Standardhöhe in Zeilen
     * @param heightKey     Schlüssel, unter dem die gezogene Höhe gemerkt wird
     * @param sourceId      Datenquelle für Autovervollständigung und Tabellen
     * @param suggestedName Vorschlag für den Namen einer neuen Datei (ohne Endung)
     */
    QuerySourceEditor(String id, int rows, String heightKey, Host host, Supplier<String> sourceId,
                      Supplier<String> suggestedName) {
        super(6);
        this.host = host;
        this.sourceId = sourceId;
        this.suggestedName = suggestedName;
        this.heightKey = heightKey;
        getStyleClass().add("query-source");

        inlineMode.setId(id + "ModeInline");
        fileMode.setId(id + "ModeFile");
        libraryMode.setId(id + "ModeLibrary");
        inlineMode.setToggleGroup(modes);
        fileMode.setToggleGroup(modes);
        libraryMode.setToggleGroup(modes);
        inlineMode.getStyleClass().add(Styles.LEFT_PILL);
        fileMode.getStyleClass().add(Styles.CENTER_PILL);
        libraryMode.getStyleClass().add(Styles.RIGHT_PILL);
        inlineMode.setGraphic(Icons.of(Feather.EDIT_3));
        fileMode.setGraphic(Icons.of(Feather.FILE_TEXT));
        libraryMode.setGraphic(Icons.of(Feather.BOOK_OPEN));
        for (ToggleButton b : List.of(inlineMode, fileMode, libraryMode)) {
            b.setMinWidth(Region.USE_PREF_SIZE);
        }
        libraryMode.setTooltip(new Tooltip(tr("Die Abfrage kommt aus der Abfrage-Bibliothek: beschrieben, mit "
                + "dokumentierten Parametern und in vielen Präsentationen verwendbar.")));
        inlineMode.setTooltip(new Tooltip(tr("Die Abfrage steht in der Konfiguration der Präsentation.")));
        fileMode.setTooltip(new Tooltip(tr("Die Abfrage steht in einer eigenen .sql-Datei (relativ zur "
                + "Konfiguration), z. B. zum Pflegen mit einem SQL-Werkzeug oder zum Vergleich in der "
                + "Versionsverwaltung.")));
        inlineMode.setSelected(true);
        HBox modeBox = new HBox(0, inlineMode, fileMode, libraryMode);
        modeBox.setId(id + "Mode");
        modes.selectedToggleProperty().addListener((o, old, now) -> {
            if (now == null) {
                // immer eine Option aktiv
                modes.selectToggle(old);
                return;
            }
            Mode wanted = now == fileMode ? Mode.FILE : now == libraryMode ? Mode.LIBRARY : Mode.INLINE;
            if (!loading && wanted != mode) {
                switchMode(wanted);
            }
        });

        expand.setId(id + "Expand");
        expand.getStyleClass().addAll(Styles.FLAT, Styles.BUTTON_ICON);
        expand.setTooltip(new Tooltip(tr("Im großen Editor öffnen (Strg+Umschalt+E)")));
        expand.setOnAction(e -> openLargeEditor());
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        toLibrary.setId(id + "ToLibrary");
        toLibrary.getStyleClass().addAll(Styles.FLAT, Styles.SMALL);
        toLibrary.setTooltip(new Tooltip(tr("Diese Abfrage mit Beschreibung in die Abfrage-Bibliothek übernehmen "
                + "und sie von dort verwenden")));
        toLibrary.setOnAction(e -> adopt());
        toLibrary.setMinWidth(Region.USE_PREF_SIZE);
        HBox toolbar = new HBox(8, modeBox, spacer, expand);
        toolbar.setAlignment(Pos.CENTER_LEFT);

        fileField.setId(id + "File");
        fileField.setPromptText(tr("Datei relativ zur Konfiguration, z. B. sql/kennzahlen.sql"));
        HBox.setHgrow(fileField, Priority.ALWAYS);
        fileField.textProperty().addListener((o, a, v) -> {
            if (!loading) {
                fileTyped(v);
            }
        });
        browse.setId(id + "FileBrowse");
        browse.setTooltip(new Tooltip(tr("Vorhandene .sql-Datei wählen")));
        browse.setOnAction(e -> chooseExisting());
        newFile.setId(id + "FileNew");
        newFile.setTooltip(new Tooltip(tr("Neue .sql-Datei mit der aktuellen Abfrage anlegen (beim Speichern)")));
        newFile.setOnAction(e -> chooseNew());
        browse.setMinWidth(Region.USE_PREF_SIZE);
        newFile.setMinWidth(Region.USE_PREF_SIZE);
        fileField.setMinWidth(120);
        fileRow = new HBox(8, fileField, browse, newFile);
        fileRow.setAlignment(Pos.CENTER_LEFT);

        libraryField.setId(id + "Library");
        libraryField.setPromptText(tr("Abfrage der Bibliothek, z. B. funds/master-data"));
        libraryField.setMinWidth(120);
        HBox.setHgrow(libraryField, Priority.ALWAYS);
        libraryField.textProperty().addListener((o, a, v) -> {
            if (!loading) {
                libraryTyped(v);
            }
        });
        pick.setId(id + "LibraryPick");
        pick.setTooltip(new Tooltip(tr("Abfrage aus der Bibliothek wählen (Suche in Titel und Beschreibung)")));
        pick.setMinWidth(Region.USE_PREF_SIZE);
        pick.setOnAction(e -> pickFromLibrary());
        openInLibrary.setId(id + "LibraryOpen");
        openInLibrary.setTooltip(new Tooltip(tr("Abfrage auf der Seite Bibliothek bearbeiten, testen und ihre "
                + "Verwendungen sehen")));
        openInLibrary.setMinWidth(Region.USE_PREF_SIZE);
        openInLibrary.setDisable(true);
        openInLibrary.setOnAction(e -> lookup().ifPresent(q -> host.openInLibrary(q.ref())));
        libraryRow = new HBox(8, libraryField, pick, openInLibrary);
        libraryRow.setAlignment(Pos.CENTER_LEFT);
        libraryInfo.setId(id + "LibraryInfo");
        libraryInfo.setWrapText(true);
        libraryInfo.getStyleClass().add(Styles.TEXT_SMALL);
        argumentsGrid.setId(id + "Arguments");
        argumentsGrid.setHgap(10);
        argumentsGrid.setVgap(6);
        this.id = id;

        hint.setId(id + "FileHint");
        hint.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
        hint.setWrapText(true);

        editor.setId(id);
        editor.setPrefRowCount(rows);
        double remembered = host.settings().size("sql." + heightKey, -1);
        if (remembered > 0) {
            editor.setPrefHeight(remembered);
        }
        editor.setOnResized(h -> host.settings().setSize("sql." + heightKey, h));
        editor.setOnExpand(this::openLargeEditor);
        editor.setCompletionSource(completionSource());
        editor.textProperty().addListener((o, a, v) -> {
            editorChanged(v);
            updateToLibrary();
        });
        editor.area().focusedProperty().addListener((o, a, focused) -> {
            if (focused) {
                // Tabellen schon laden, damit die Vervollständigung sie gleich kennt
                String sid = sourceId.get();
                if (sid != null && !host.schema().known(sid)) {
                    host.schema().request(sid, null);
                }
            }
        });

        HBox adoptRow = new HBox(toLibrary);
        adoptRow.setAlignment(Pos.CENTER_RIGHT);
        adoptRow.managedProperty().bind(toLibrary.managedProperty());
        adoptRow.visibleProperty().bind(toLibrary.visibleProperty());
        getChildren().setAll(toolbar, fileRow, hint, libraryRow, libraryInfo, argumentsGrid, editor, adoptRow);
        disabledProperty().addListener((o, a, v) -> updateToLibrary());
        showMode();
    }

    private final String id;

    private SqlEditor.CompletionSource completionSource() {
        return new SqlEditor.CompletionSource() {
            @Override
            public List<TableInfo> tables(Runnable onLoaded) {
                String sid = sourceId.get();
                if (sid == null) {
                    return List.of();
                }
                SchemaCache cache = host.schema();
                if (!cache.known(sid) || cache.state(sid).loading()) {
                    cache.request(sid, onLoaded);
                }
                return cache.state(sid).tables();
            }

            @Override
            public Collection<String> parameters() {
                return host.parameters();
            }
        };
    }

    /** Wird nach Änderungen durch den Anwender aufgerufen ({@link #query()}, {@link #queryFile()} lesen). */
    void setOnChange(Runnable action) {
        this.onChange = action == null ? () -> { } : action;
    }

    /** Stand aus dem Modell anzeigen, ohne Änderungen zu melden. */
    void load(String query, String queryFile, String libraryQuery, Map<String, String> args) {
        loading = true;
        try {
            inlineQuery = query == null ? "" : query;
            path = queryFile == null ? "" : queryFile.strip();
            libraryRef = libraryQuery == null ? "" : libraryQuery.strip();
            arguments.clear();
            if (args != null) {
                arguments.putAll(args);
            }
            mode = !libraryRef.isEmpty() ? Mode.LIBRARY : !path.isEmpty() ? Mode.FILE : Mode.INLINE;
            modes.selectToggle(toggle(mode));
            fileField.setText(path);
            libraryField.setText(libraryRef);
            showMode();
        } finally {
            loading = false;
        }
    }

    /** Direkt eingegebene Abfrage (bleibt auch in den anderen Modi erhalten); {@code null}, wenn leer. */
    String query() {
        return inlineQuery.isBlank() ? null : inlineQuery;
    }

    /** Pfad der Abfrage-Datei; {@code null} außerhalb des Dateimodus oder ohne Pfad. */
    String queryFile() {
        return mode == Mode.FILE && !path.isBlank() ? path : null;
    }

    /** Referenz der Bibliotheks-Abfrage; {@code null} außerhalb des Bibliotheksmodus oder ohne Referenz. */
    String libraryQuery() {
        return mode == Mode.LIBRARY && !libraryRef.isBlank() ? libraryRef : null;
    }

    /** Zuordnung der Parameter der Bibliotheks-Abfrage (nur im Bibliotheksmodus, ohne leere Einträge). */
    Map<String, String> arguments() {
        return libraryQuery() == null ? new LinkedHashMap<>() : PresentationModel.cleanArguments(arguments);
    }

    /** Abfrage, die gilt: Inhalt der Datei, der Bibliotheks-Abfrage bzw. die direkt eingegebene. */
    Optional<String> effectiveQuery() {
        if (libraryQuery() != null) {
            return lookup().map(LibraryQuery::sql);
        }
        if (queryFile() != null) {
            return host.files().text(path);
        }
        return Optional.ofNullable(query());
    }

    Mode mode() {
        return mode;
    }

    SqlEditor editor() {
        return editor;
    }

    TextField fileField() {
        return fileField;
    }

    Label hint() {
        return hint;
    }

    boolean isFileMode() {
        return mode == Mode.FILE;
    }

    void setPromptText(String text) {
        editor.setPromptText(text);
    }

    /** Text an der Cursorposition einfügen (Tabellen-Browser). */
    void insert(String text) {
        if (editor.isEditable() && !isDisabled()) {
            editor.replaceSelection(text);
            editor.requestFocus();
        }
    }

    // --- Umschalten und Datei wählen -------------------------------------------------------------------

    private ToggleButton toggle(Mode m) {
        return switch (m) {
            case INLINE -> inlineMode;
            case FILE -> fileMode;
            case LIBRARY -> libraryMode;
        };
    }

    /** Zurück zum Umschalter des aktuellen Modus (Auswahl abgebrochen). */
    private void revertToggle() {
        loading = true;
        modes.selectToggle(toggle(mode));
        loading = false;
    }

    private void switchMode(Mode target) {
        host.commitStep();
        String current = editor.getText();
        if (target == Mode.FILE) {
            Optional<Path> chosen = current.isBlank() ? chooseFile() : chooseSaveFile();
            if (chosen.isEmpty()) {
                revertToggle();
                return;
            }
            String relative = host.files().relativize(chosen.get());
            if (!current.isBlank()) {
                host.files().edit(relative, current);
                host.fileEdited();
            }
            path = relative;
        } else if (target == Mode.LIBRARY) {
            if (libraryRef.isBlank() || lookup().isEmpty()) {
                Optional<LibraryQuery> chosen = host.dialogs().chooseLibraryQuery(host.library().all(),
                        lookup().orElse(null));
                if (chosen.isEmpty()) {
                    revertToggle();
                    return;
                }
                useLibraryQuery(chosen.get());
            }
        } else {
            // Inhalt der Datei bzw. der Bibliotheks-Abfrage wird zur direkten Abfrage, die Datei bleibt liegen
            if (mode == Mode.FILE && !path.isBlank()) {
                host.files().text(path).ifPresent(text -> inlineQuery = text);
            } else if (mode == Mode.LIBRARY && inlineQuery.isBlank()) {
                lookup().ifPresent(q -> inlineQuery = q.sql());
            }
        }
        mode = target;
        loading = true;
        fileField.setText(path);
        libraryField.setText(libraryRef);
        loading = false;
        showMode();
        onChange.run();
        host.commitStep();
    }

    // --- Bibliothek ----------------------------------------------------------------------------------------

    /** Die gewählte Bibliotheks-Abfrage, falls es sie gibt. */
    private Optional<LibraryQuery> lookup() {
        if (libraryRef.isBlank() || !QueryLibrary.isValidRef(libraryRef)) {
            return Optional.empty();
        }
        return Optional.ofNullable(host.library().find(libraryRef).query());
    }

    /** Referenz und Zuordnung auf eine gewählte Abfrage setzen; Zuordnungen fremder Parameter entfallen. */
    private void useLibraryQuery(LibraryQuery q) {
        var lookup = host.library().find(q.id());
        libraryRef = lookup.found() && lookup.query().ref().equals(q.ref()) ? q.id() : q.ref();
        arguments.keySet().removeIf(name -> q.parameter(name).isEmpty());
    }

    private void pickFromLibrary() {
        host.dialogs().chooseLibraryQuery(host.library().all(), lookup().orElse(null)).ifPresent(q -> {
            host.commitStep();
            useLibraryQuery(q);
            loading = true;
            libraryField.setText(libraryRef);
            loading = false;
            showMode();
            onChange.run();
            host.commitStep();
        });
    }

    private void libraryTyped(String value) {
        libraryRef = value == null ? "" : value.strip();
        showMode();
        onChange.run();
    }

    /** Titel, Beschreibung und Datenquelle der gewählten Abfrage bzw. warum es sie nicht gibt. */
    private void showLibraryInfo() {
        libraryInfo.getStyleClass().removeAll(Styles.DANGER, Styles.TEXT_MUTED);
        argumentsGrid.getChildren().clear();
        openInLibrary.setDisable(true);
        if (libraryRef.isBlank()) {
            libraryInfo.setText(tr("Noch keine Abfrage gewählt: „Auswählen …“ zeigt die Abfragen der Bibliothek."));
            libraryInfo.getStyleClass().add(Styles.TEXT_MUTED);
            return;
        }
        var lookup = host.library().find(libraryRef);
        if (!lookup.found()) {
            libraryInfo.setText(String.join("\n", lookup.problems()));
            libraryInfo.getStyleClass().add(Styles.DANGER);
            return;
        }
        LibraryQuery q = lookup.query();
        openInLibrary.setDisable(false);
        StringBuilder text = new StringBuilder(q.title().current());
        if (!q.description().isEmpty()) {
            text.append(" – ").append(q.description().current());
        }
        text.append('\n').append(q.source() == null
                ? tr("Ohne Datenquelle in der Bibliothek: im Binding angeben.")
                : tr("Datenquelle der Bibliothek: %s (eine eigene im Binding hat Vorrang)", q.source()));
        if (!lookup.shadowed().isEmpty()) {
            text.append('\n').append(tr("Verdeckt die gleichnamige Abfrage in: %s", String.join(", ",
                    lookup.shadowed().stream().map(LibraryQuery::library).toList())));
        }
        libraryInfo.setText(text.toString());
        showArguments(q);
    }

    /** Zuordnungsraster: je Parameter der Bibliotheks-Abfrage ein Wert oder Präsentationsparameter. */
    private void showArguments(LibraryQuery q) {
        if (q.parameters().isEmpty()) {
            Label none = new Label(tr("Die Abfrage hat keine Parameter."));
            none.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
            argumentsGrid.add(none, 0, 0, 4, 1);
            return;
        }
        argumentsGrid.addRow(0, header(tr("Parameter")), header(tr("Typ")), header(tr("Wert")),
                header(tr("Beschreibung")));
        Map<String, ParameterType> presentation = host.parameterTypes();
        int row = 1;
        for (LibraryParameter p : q.parameters()) {
            ComboBox<String> value = new ComboBox<>();
            value.setId(id + "Arg-" + p.name());
            value.setEditable(true);
            value.setPrefWidth(220);
            List<String> choices = new ArrayList<>();
            presentation.forEach((name, type) -> {
                if (type == p.type()) {
                    choices.add(":" + name);
                }
            });
            value.setItems(FXCollections.observableArrayList(choices));
            value.setPromptText(automatic(p, presentation));
            String current = arguments.getOrDefault(p.name(), "");
            value.setValue(current);
            value.getEditor().setText(current);
            markMissing(value, p, presentation);
            value.getEditor().textProperty().addListener((o, a, v) -> {
                if (loading) {
                    return;
                }
                if (v == null || v.isBlank()) {
                    arguments.remove(p.name());
                } else {
                    arguments.put(p.name(), v.strip());
                }
                markMissing(value, p, presentation);
                onChange.run();
            });
            value.focusedProperty().addListener((o, a, focused) -> {
                if (!focused) {
                    host.commitStep();
                }
            });
            Label type = new Label(LibraryDialogs.typeLabel(p.type()));
            type.setMinWidth(Region.USE_PREF_SIZE);
            Label name = new Label(":" + p.name());
            name.setMinWidth(Region.USE_PREF_SIZE);
            Label description = new Label(p.description().current());
            description.setWrapText(true);
            description.getStyleClass().add(Styles.TEXT_SMALL);
            value.setMinWidth(120);
            argumentsGrid.addRow(row++, name, type, value, description);
        }
    }

    /** Was ohne Eintrag gilt (Platzhaltertext des Felds). */
    private static String automatic(LibraryParameter p, Map<String, ParameterType> presentation) {
        if (presentation.containsKey(p.name())) {
            return tr("automatisch: :%s", p.name());
        }
        if (p.defaultValue() != null) {
            return tr("Standard: %s", p.defaultValue());
        }
        return tr("Wert oder :Parameter angeben");
    }

    /** Rot, wenn der Parameter weder Eintrag noch gleichnamigen Parameter noch Standardwert hat. */
    private void markMissing(ComboBox<String> field, LibraryParameter p, Map<String, ParameterType> presentation) {
        String value = arguments.get(p.name());
        boolean missing = value == null && !presentation.containsKey(p.name()) && p.defaultValue() == null
                || value != null && QueryArguments.isReference(value)
                && !presentation.containsKey(QueryArguments.referenceName(value));
        field.pseudoClassStateChanged(Styles.STATE_DANGER, missing);
    }

    private static Label header(String text) {
        Label label = new Label(text);
        label.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
        label.setMinWidth(Region.USE_PREF_SIZE);
        return label;
    }

    /** „In Bibliothek übernehmen“ nur mit Abfrage und außerhalb des Bibliotheksmodus. */
    private void updateToLibrary() {
        boolean show = mode != Mode.LIBRARY && !editor.getText().isBlank();
        toLibrary.setVisible(show);
        toLibrary.setManaged(show);
    }

    /** Aktuelle Abfrage als Bibliotheks-Abfrage anlegen und das Binding darauf umstellen. */
    private void adopt() {
        String sql = editor.getText();
        if (sql.isBlank()) {
            return;
        }
        QueryLibrary library = host.library();
        List<String> writable = library.libraries().stream().filter(l -> !l.readOnly())
                .map(QueryLibrary.Library::id).toList();
        if (writable.isEmpty()) {
            host.dialogs().inform(tr("Keine beschreibbare Bibliothek"), library.libraries().isEmpty()
                    ? tr("Es ist keine Abfrage-Bibliothek eingerichtet (%s).",
                            com.pptupdater.core.library.LibrariesConfig.FILE_NAME)
                    : tr("Alle Bibliotheken sind schreibgeschützt (readOnly in %s).",
                            com.pptupdater.core.library.LibrariesConfig.FILE_NAME));
            return;
        }
        Map<String, ParameterType> types = host.parameterTypes();
        List<LibraryParameter> parameters = new ArrayList<>();
        try {
            for (String name : NamedParameterSql.parse(sql).parameterNames()) {
                parameters.add(new LibraryParameter(name, types.getOrDefault(name, ParameterType.STRING), null,
                        LocalizedText.EMPTY));
            }
        } catch (IllegalArgumentException e) {
            host.dialogs().inform(tr("Abfrage fehlerhaft"), String.valueOf(e.getMessage()));
            return;
        }
        String name = suggestedName.get() == null || suggestedName.get().isBlank() ? "abfrage"
                : suggestedName.get().strip().toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}_-]+", "-")
                .replaceAll("^-+|-+$", "");
        LibraryAdoption adoption = new LibraryAdoption(new LibraryQuery(writable.getFirst(),
                name.isEmpty() ? "abfrage" : name, null, LocalizedText.EMPTY, LocalizedText.EMPTY, sourceId.get(),
                List.of(), parameters, List.of(), sql.strip()), writable, library);
        Optional<LibraryQuery> created = host.dialogs().adoptLibraryQuery(adoption);
        if (created.isEmpty()) {
            return;
        }
        try {
            Workspace.saveLibraryQuery(created.get());
        } catch (IOException e) {
            host.dialogs().inform(tr("Abfrage nicht gespeichert"), created.get().file() + ": "
                    + e.getMessage());
            return;
        }
        library.invalidate();
        host.commitStep();
        if (mode == Mode.FILE && !path.isBlank()) {
            host.files().text(path).ifPresent(text -> inlineQuery = text);
        }
        libraryRef = adoption.reference(created.get());
        arguments.clear();
        mode = Mode.LIBRARY;
        loading = true;
        modes.selectToggle(libraryMode);
        libraryField.setText(libraryRef);
        loading = false;
        showMode();
        onChange.run();
        host.commitStep();
    }

    private void chooseExisting() {
        chooseFile().ifPresent(chosen -> setPath(host.files().relativize(chosen)));
    }

    private void chooseNew() {
        String current = editor.getText();
        chooseSaveFile().ifPresent(chosen -> {
            String relative = host.files().relativize(chosen);
            host.files().edit(relative, current);
            host.fileEdited();
            setPath(relative);
        });
    }

    private void setPath(String relative) {
        host.commitStep();
        mode = Mode.FILE;
        path = relative;
        loading = true;
        fileField.setText(relative);
        loading = false;
        showMode();
        onChange.run();
        host.commitStep();
    }

    private Optional<Path> chooseFile() {
        Path dir = host.files().resolve(path).map(Path::getParent)
                .or(() -> host.files().baseDir().map(b -> b.resolve("sql")))
                .filter(d -> d.toFile().isDirectory())
                .or(() -> host.files().baseDir())
                .orElse(null);
        return host.dialogs().chooseFile(tr("Abfrage-Datei wählen"), dir, tr("SQL-Dateien"), "*.sql");
    }

    private Optional<Path> chooseSaveFile() {
        Path base = host.files().baseDir().orElse(Path.of("."));
        String name = suggestedName.get() == null || suggestedName.get().isBlank() ? "abfrage"
                : suggestedName.get().strip().replaceAll("[^\\p{L}\\p{N}_.-]+", "_");
        Path initial = host.files().resolve(path).orElse(base.resolve("sql").resolve(name + ".sql"));
        return host.dialogs().chooseSaveFile(tr("Abfrage in Datei speichern"), initial, tr("SQL-Dateien"), "*.sql")
                .map(p -> p.getFileName().toString().contains(".") ? p : p.resolveSibling(p.getFileName() + ".sql"));
    }

    private void fileTyped(String value) {
        path = value == null ? "" : value.strip();
        if (!path.isEmpty() && mode != Mode.FILE) {
            mode = Mode.FILE;
            loading = true;
            modes.selectToggle(fileMode);
            loading = false;
        }
        showMode();
        onChange.run();
    }

    private void editorChanged(String value) {
        if (loading) {
            return;
        }
        if (mode == Mode.FILE && !path.isBlank()) {
            host.files().edit(path, value);
            host.fileEdited();
        } else if (mode == Mode.INLINE) {
            inlineQuery = value == null ? "" : value;
            onChange.run();
        }
    }

    /** Felder und Editorinhalt passend zum Modus. */
    private void showMode() {
        boolean file = mode == Mode.FILE;
        boolean library = mode == Mode.LIBRARY;
        fileRow.setVisible(file);
        fileRow.setManaged(file);
        hint.setVisible(file);
        hint.setManaged(file);
        for (javafx.scene.Node n : List.of(libraryRow, libraryInfo, argumentsGrid)) {
            n.setVisible(library);
            n.setManaged(library);
        }
        boolean was = loading;
        loading = true;
        try {
            if (file) {
                hint.setText(fileHint());
                editor.setText(path.isBlank() ? "" : host.files().text(path).orElse(""));
                editor.setEditable(!path.isBlank());
            } else if (library) {
                showLibraryInfo();
                editor.setText(lookup().map(LibraryQuery::sql).orElse(""));
                editor.setEditable(false);
            } else {
                editor.setText(inlineQuery);
                editor.setEditable(true);
            }
        } finally {
            loading = was;
        }
        updateToLibrary();
    }

    private String fileHint() {
        if (path.isBlank()) {
            return tr("Noch keine Datei gewählt: „Durchsuchen …“ wählt eine vorhandene, „Neue Datei …“ legt eine an.");
        }
        boolean onDisk = host.files().resolve(path).map(p -> p.toFile().isFile()).orElse(false);
        return onDisk
                ? tr("Abfrage aus Datei %s – Änderungen werden beim Speichern in die Datei geschrieben.", path)
                : tr("Datei %s nicht gefunden – wird beim Speichern mit dieser Abfrage angelegt.", path);
    }

    // --- großer Editor -----------------------------------------------------------------------------------

    private void openLargeEditor() {
        if (isDisabled() || !editor.isEditable() || getScene() == null) {
            return;
        }
        String title = mode == Mode.FILE && !path.isBlank() ? tr("Abfrage bearbeiten – %s", path) : tr("Abfrage bearbeiten");
        SqlEditorWindow.edit(getScene().getWindow(), title, editor.getText(), completionSource(), host.schema(),
                sourceId.get(), host.settings()).ifPresent(text -> {
                    if (!text.equals(editor.getText())) {
                        host.commitStep();
                        editor.setText(text);
                        host.commitStep();
                    }
                });
    }
}
