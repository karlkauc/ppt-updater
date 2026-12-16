package com.pptupdater.ui;

import static com.pptupdater.core.i18n.I18n.tr;

import atlantafx.base.controls.CustomTextField;
import atlantafx.base.theme.Styles;
import atlantafx.base.theme.Tweaks;
import com.pptupdater.core.config.BindingType;
import com.pptupdater.core.config.ConfigException;
import com.pptupdater.core.config.ConfigValidator;
import com.pptupdater.core.config.DataSourcesConfig;
import com.pptupdater.core.config.ParameterType;
import com.pptupdater.core.library.QueryLibrary;
import com.pptupdater.core.config.PresentationConfig;
import com.pptupdater.core.config.SeriesConfig;
import com.pptupdater.core.run.SeriesRunner;
import com.pptupdater.core.data.DataSources;
import com.pptupdater.core.data.Connectors;
import com.pptupdater.core.data.DataSourceConnector;
import com.pptupdater.core.PptUpdater;
import com.pptupdater.core.config.LoadedPresentation;
import com.pptupdater.core.run.RunException;
import com.pptupdater.core.run.RunRequest;
import com.pptupdater.core.run.RunResult;
import com.pptupdater.core.data.QueryResult;
import com.pptupdater.core.data.TableInfo;
import com.pptupdater.core.format.ValueFormatter;
import com.pptupdater.core.pptx.ShapeRenamer;
import com.pptupdater.core.document.TemplatePreview;
import com.pptupdater.core.pptx.SlidePreview;
import com.pptupdater.core.pptx.TemplateShapes;
import com.pptupdater.core.pptx.TemplateShapes.ShapeInfo;
import com.pptupdater.core.run.OutputNames;
import com.pptupdater.core.secret.PasswordResolver;
import com.pptupdater.core.workspace.PresentationEntry;
import com.pptupdater.core.workspace.Workspace;
import com.pptupdater.ui.PresentationModel.Binding;
import com.pptupdater.ui.PresentationModel.Parameter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.function.Function;
import java.util.stream.Collectors;
import javafx.beans.binding.Bindings;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.transformation.FilteredList;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Spinner;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.control.MenuItem;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;
import org.kordamp.ikonli.feather.Feather;

/**
 * Seite „Präsentationen“ für den Power-User (F1–F3, F8–F14 soweit Muss/Soll): Präsentationen anlegen,
 * Vorlage hinterlegen, Laufparameter definieren, Bindings bearbeiten und Abfragen mit Datenvorschau testen.
 * Änderungen werden erst mit „Speichern“ geschrieben.
 */
final class PresentationsView extends SplitPane implements Refreshable, PageActions, RibbonPage, UnsavedChanges {

    private static final int PREVIEW_ROWS = 50;

    private final Workspace workspace;
    private final AppSettings settings;
    private final Dialogs dialogs;
    private final Executor executor;
    private final PasswordResolver passwords;
    /** Ungespeicherter Stand der Seite Datenquellen (leer ohne Änderungen). */
    private final java.util.function.Supplier<Optional<DataSourcesConfig>> unsavedDataSources;
    /** Ob die letzte Testabfrage ungespeicherte Datenquellen verwendet hat (Hinweis neben dem Ergebnis). */
    private boolean previewUsedUnsaved;
    private final Toasts toasts;

    private final ListView<PresentationEntry> list = new ListView<>();
    private final BooleanProperty dirty = new SimpleBooleanProperty(false);
    private final Label banner = new Label();
    /** Höchsthöhe der Meldungsleiste; längere Prüfergebnisse scrollen. */
    private static final double BANNER_MAX_HEIGHT = 220;
    private final VBox editor = new VBox(14);
    private final VBox emptyState = new VBox(8);
    private final Label title = new Label();
    private final Label editorSubtitle = Ui.subtitle("");

    private PresentationEntry current;
    private PresentationModel model;
    private List<ShapeInfo> shapes = List.of();
    private String shapesError;
    private boolean updating;
    private boolean switching;

    // Allgemein
    private final TextField name = new TextField();
    private final Label templateLabel = new Label();
    private final TextField output = new TextField();
    private final Label outputPreview = new Label();
    private final ComboBox<String> locale = new ComboBox<>(FXCollections.observableArrayList(
            "", "de-DE", "de-AT", "de-CH", "en-GB", "en-US", "fr-FR", "it-IT"));
    private final VBox parameterRows = new VBox(8);
    private final VBox checkRows = new VBox(12);
    private final CheckBox seriesEnabled = new CheckBox(tr("Serienlauf: eine Präsentation je Wert eines Parameters"));
    private final ComboBox<String> seriesParameter = new ComboBox<>();
    private final ComboBox<String> seriesSource = new ComboBox<>();
    /** Werte-Abfrage des Serienlaufs (angelegt in {@link #buildSeries()}). */
    private QuerySourceEditor seriesQuery;
    private final TextArea seriesValues = new TextArea();
    private final Label seriesInfo = new Label();
    private final VBox seriesFields = new VBox(10);

    // Bindings
    private final TableView<Binding> bindingTable = new TableView<>();
    /** Suchfeld über der Binding-Tabelle (Strg+F). */
    private final CustomTextField bindingFilter = new CustomTextField();
    private final Label bindingFilterCount = new Label();
    /** Gefilterte Sicht auf {@code model.bindings}; die Tabelle zeigt nur diese. */
    private FilteredList<Binding> visibleBindings = new FilteredList<>(FXCollections.observableArrayList());
    /** Ein Filter ist gesetzt: Umsortieren ist dann gesperrt. */
    private final BooleanProperty filterActive = new SimpleBooleanProperty();
    private Node bindingPlaceholder;
    private final VBox bindingEditor = new VBox(12);
    private final ComboBox<String> shape = new ComboBox<>();
    private final ComboBox<BindingType> type = new ComboBox<>(FXCollections.observableArrayList(BindingType.values()));
    private final CheckBox manual = new CheckBox(tr("Manuell gepflegt (nie überschreiben)"));
    private final ComboBox<String> source = new ComboBox<>();
    /** Abfrage des Bindings: direkt oder aus Datei (angelegt in {@link #buildBindingEditor()}). */
    private QuerySourceEditor bindingQuery;
    /** Abfrage-Dateien der Präsentation mit bearbeiteten, noch nicht gespeicherten Inhalten. */
    private final QueryFiles queryFiles = new QueryFiles(() -> current == null || !current.isValid() ? null
            : current.presentation().baseDir());
    /** Tabellen und Spalten je Datenquelle (Tabellen-Browser, Autovervollständigung). */
    private SchemaCache schema;
    /** Abfrage-Bibliothek (lazy, siehe {@link #library()}). */
    private QueryLibrary library;
    private final javafx.scene.control.TitledPane tableBrowser = new javafx.scene.control.TitledPane();
    private TableBrowser tables;
    /** Umgebung der Abfragefelder (Bindings, Prüfregeln, Serie). */
    private final QuerySourceEditor.Host queryHost = new QuerySourceEditor.Host() {
        @Override
        public QueryFiles files() {
            return queryFiles;
        }

        @Override
        public Dialogs dialogs() {
            return dialogs;
        }

        @Override
        public AppSettings settings() {
            return settings;
        }

        @Override
        public SchemaCache schema() {
            return schema;
        }

        @Override
        public Map<String, ParameterType> parameterTypes() {
            Map<String, ParameterType> types = new LinkedHashMap<>();
            if (model != null) {
                model.parameters.stream().filter(p -> PresentationModel.blank(p.name) != null)
                        .forEach(p -> types.put(p.name.strip(), p.type == null ? ParameterType.STRING : p.type));
            }
            return types;
        }

        @Override
        public QueryLibrary library() {
            return PresentationsView.this.library();
        }

        @Override
        public void commitStep() {
            commitUndoStep();
        }

        @Override
        public void fileEdited() {
            changed();
        }

        @Override
        public void openInLibrary(String ref) {
            onOpenLibrary.accept(ref);
        }
    };
    /** „In Bibliothek öffnen“ (setzt das Hauptfenster). */
    private java.util.function.Consumer<String> onOpenLibrary = ref -> { };
    /** Tabellen-Spalten mit Format (Liste statt Freitext). */
    private final ColumnListEditor columns = new ColumnListEditor("binding-columns", true,
            tr("Keine Spalten gewählt: alle Spalten der Abfrage in ihrer Reihenfolge."), this::dialogs,
            list -> edit(b -> b.columns = new ArrayList<>(list)));
    private final Spinner<Integer> headerRows = new Spinner<>(0, 20, 1);
    private final TextField category = new TextField();
    /** Reihen-Spalten eines Charts in der Reihenfolge der Reihen. */
    private final ColumnListEditor series = new ColumnListEditor("binding-series", false,
            tr("Eine Spalte je Reihe, in der Reihenfolge des Charts; leer bei langer Form."), this::dialogs,
            list -> edit(b -> b.series = new ArrayList<>(list)));
    private final TextArea rules = new TextArea();
    private final GridPane rulesFields = new GridPane();
    private final GridPane shapeFields = new GridPane();
    private final ComboBox<com.pptupdater.core.config.TextRows> textRows = new ComboBox<>(
            FXCollections.observableArrayList(com.pptupdater.core.config.TextRows.values()));
    private final TextArea textLinks = new TextArea();
    private final TextField shapeLink = new TextField();
    private final TextField sizeColumn = new TextField();
    private final TextField sizeMax = new TextField();
    private final ComboBox<com.pptupdater.core.config.SizeConfig.Direction> sizeDirection = new ComboBox<>(
            FXCollections.observableArrayList(com.pptupdater.core.config.SizeConfig.Direction.values()));
    private final TextField altText = new TextField();
    private final CheckBox dynamicColumns = new CheckBox();
    private final TextArea mergeColumns = new TextArea();
    private final Spinner<Integer> footerRows = new Spinner<>(0, 20, 0);
    /** Zeilen je Folie (Folgefolien); 0 = alle Zeilen auf einer Folie. */
    private final Spinner<Integer> rowsPerSlide = new Spinner<>(0, 500, 0);
    private final TextField bubbleSize = new TextField();
    private final TextField categoryGroup = new TextField();
    private final ComboBox<com.pptupdater.core.config.AxisScale> axisScale = new ComboBox<>();
    private final TextField axisMin = new TextField();
    private final TextField axisMax = new TextField();
    private final TextField axisMajorUnit = new TextField();
    private final TextField axisFormat = new TextField();
    /** Rand in Prozent bei Skalierung aus den Daten. */
    private final TextField axisPadding = new TextField();
    private final ComboBox<com.pptupdater.core.config.AxisPadding> axisPaddingOf = new ComboBox<>();
    private final CheckBox axisIncludeZero = new CheckBox();
    private final Label axisLimitsLabel = new Label();
    private final HBox axisLimits = new HBox(8);
    private final Label axisPaddingLabel = new Label();
    private final HBox axisPaddingRow = new HBox(8);
    private final Label axisHint = new Label();
    private final ComboBox<com.pptupdater.core.config.DataLabels> dataLabels = new ComboBox<>();
    private final TextField numberFormat = new TextField();
    private final TextArea seriesColors = new TextArea();
    private final TextArea categoryColors = new TextArea();
    /** Farbnamen aus farben.json als Hinweis unter den Farbfeldern. */
    private final Label colorNames = new Label();
    /** Spalten der letzten Testabfrage, für die Auswahlmenüs „Spalte“. */
    private List<String> testedColumns = List.of();
    /** {@link #testedColumns} stammen aus {@code @column} einer Bibliotheks-Abfrage, nicht aus einem Test. */
    private boolean columnsFromLibrary;
    private final TextField seriesColumn = new TextField();
    private final TextField valueColumn = new TextField();
    private final GridPane tableFields = new GridPane();
    private final GridPane slideFields = new GridPane();
    private final GridPane textFields = new GridPane();
    private final ComboBox<com.pptupdater.core.config.SlideMode> slideMode = new ComboBox<>(
            FXCollections.observableArrayList(com.pptupdater.core.config.SlideMode.values()));
    private final ComboBox<com.pptupdater.core.config.TextTarget> textTarget = new ComboBox<>(
            FXCollections.observableArrayList(com.pptupdater.core.config.TextTarget.values()));
    private final Label slideModeHint = new Label();
    /** Dokumenteigenschaften und Schutz (Reiter Allgemein). */
    private final TextField docTitle = new TextField();
    private final TextField docSubject = new TextField();
    private final TextField docAuthor = new TextField();
    private final TextField docKeywords = new TextField();
    private final TextField docCategory = new TextField();
    private final TextField docStatus = new TextField();
    private final TextArea docCustom = new TextArea();
    private final CheckBox markFinal = new CheckBox();
    private final TextField passwordEnv = new TextField();
    /** Eigene CI-Farben der Präsentation (Reiter Farben). */
    private final ColorEditor presentationColors = new ColorEditor("pres-", () -> general(m -> m.colors =
            this.presentationColors.value()), List.of(
            tr("Eigene oder geänderte Farben nur für diese Präsentation; ein Name aus farben.json wird hier "
                    + "übersteuert."),
            tr("Leer: die Palette aus farben.json. Eine eigene Palette ersetzt sie für diese Präsentation."),
            tr("Ergänzt bzw. übersteuert die festen Farben je Reihe aus farben.json."),
            tr("Ergänzt bzw. übersteuert die festen Farben je Kategorie aus farben.json.")));
    /** Folien anhängen (Reiter Allgemein). */
    private final VBox appendRows = new VBox(8);
    private final GridPane chartFields = new GridPane();
    private final HBox testValues = new HBox(8);
    private final Map<String, TextField> testInputs = new LinkedHashMap<>();
    private final Label previewInfo = new Label();
    private final TableView<List<Object>> preview = new TableView<>();

    // Shapes der Vorlage
    private final TableView<ShapeInfo> shapeTable = new TableView<>();

    // Folienvorschau (F14)
    private static final int PREVIEW_WIDTH = 880;
    private final javafx.scene.image.ImageView slideImage = new javafx.scene.image.ImageView();
    private final javafx.scene.layout.Pane slideOverlay = new javafx.scene.layout.Pane();
    private final Label slideLabel = new Label();
    private final Label boxInfo = new Label();
    private final Button boxAction = new Button();
    private final Button boxRename = new Button();
    /** Nach dem Neuladen der Vorschau: Folie und auszuwählendes Shape (z. B. nach dem Umbenennen). */
    private int resetSlide = 1;
    private String resetSelect;
    private final Map<Integer, javafx.scene.image.Image> slideImages = new java.util.HashMap<>();
    private final Map<Integer, List<SlidePreview.ShapeBox>> slideBoxes = new java.util.HashMap<>();
    private final Map<String, javafx.scene.shape.Rectangle> boxNodes = new LinkedHashMap<>();
    private Path previewTemplate;
    private final javafx.scene.control.ToggleButton withData = new javafx.scene.control.ToggleButton(tr("Mit Daten"),
            Icons.of(Feather.DATABASE));
    private final Label dataInfo = new Label();
    private int previewSlide = 1;
    private int previewSlides;
    private String selectedBox;
    private Tab previewTab;
    private final TabPane tabs = new TabPane();

    // Menüband
    private final Button addButton = new Button();
    private final Button duplicateButton = new Button();
    private final Button deleteButton = new Button();
    private final Button saveButton = new Button();
    private final Button discardButton = new Button();
    private final Button checkButton = new Button();
    private final javafx.collections.ObservableList<Ribbon.Tab> contextualTabs =
            FXCollections.observableArrayList();
    private final javafx.beans.property.StringProperty selection = new javafx.beans.property.SimpleStringProperty("");
    private List<RibbonGroup> ribbonGroups;

    // Rückgängig/Wiederholen: Stände der Konfiguration; Tippen wird nach kurzer Pause zu einem Schritt
    private static final int UNDO_LIMIT = 100;
    private final java.util.Deque<PresentationConfig> undoStack = new java.util.ArrayDeque<>();
    private final java.util.Deque<PresentationConfig> redoStack = new java.util.ArrayDeque<>();
    private final javafx.beans.property.BooleanProperty canUndo = new javafx.beans.property.SimpleBooleanProperty();
    private final javafx.beans.property.BooleanProperty canRedo = new javafx.beans.property.SimpleBooleanProperty();
    private final javafx.animation.PauseTransition undoPause =
            new javafx.animation.PauseTransition(javafx.util.Duration.millis(600));
    private PresentationConfig lastSnapshot;
    /** Stand der Konfigurationsdatei beim Laden, um fremde Änderungen zu erkennen. */
    private java.nio.file.attribute.FileTime loadedStamp;
    private PresentationConfig savedSnapshot;
    private boolean keepHistory;
    private Ribbon.Tab bindingTools;
    /** Zuletzt fokussiertes Eingabefeld im Editor; nach dem Speichern bekommt es den Fokus zurück. */
    private Node lastEditorFocus;

    PresentationsView(Workspace workspace, AppSettings settings, Dialogs dialogs, Executor executor,
                      PasswordResolver passwords, Toasts toasts,
                      java.util.function.Supplier<Optional<DataSourcesConfig>> unsavedDataSources) {
        this.toasts = toasts;
        this.unsavedDataSources = unsavedDataSources;
        this.workspace = workspace;
        this.settings = settings;
        this.dialogs = dialogs;
        this.executor = executor;
        this.passwords = passwords;
        this.schema = new SchemaCache(this::prepareTables, executor);
        getStyleClass().add("presentations-view");
        getItems().addAll(buildList(), buildEditor());
        setDividerPositions(0.24);
        ribbonGroups = buildRibbon();
        trackEditorFocus();
        reloadList(settings.lastPresentation().orElse(null));
    }

    /** Merkt sich das zuletzt fokussierte Element im Editor (beim Klick auf „Speichern“ liegt der Fokus im Menüband). */
    private void trackEditorFocus() {
        javafx.beans.value.ChangeListener<Node> focus = (o, a, node) -> {
            if (node != null && isInEditor(node)) {
                lastEditorFocus = node;
            }
        };
        sceneProperty().addListener((o, oldScene, newScene) -> {
            if (oldScene != null) {
                oldScene.focusOwnerProperty().removeListener(focus);
            }
            if (newScene != null) {
                newScene.focusOwnerProperty().addListener(focus);
            }
        });
    }

    private boolean isInEditor(Node node) {
        for (Node n = node; n != null; n = n.getParent()) {
            if (n == editor) {
                return true;
            }
        }
        return false;
    }

    // --- Menüband und Statusleiste ------------------------------------------------------------

    private List<RibbonGroup> buildRibbon() {
        RibbonGroup.large(addButton, tr("Neue Präsentation"), Feather.FILE_PLUS);
        RibbonGroup.tip(addButton, tr("Neue Präsentation"), tr("Strg+N"), tr("PowerPoint-Vorlage wählen und als neue"
                + " Präsentation einrichten."));
        RibbonGroup.small(duplicateButton, tr("Duplizieren"), Feather.COPY);
        RibbonGroup.tip(duplicateButton, tr("Duplizieren"), tr("Strg+D"),
                tr("Kopie der gewählten Präsentation anlegen."));
        RibbonGroup.small(deleteButton, tr("Löschen"), Feather.TRASH_2);
        RibbonGroup.tip(deleteButton, tr("Löschen"), tr("Entf"), tr("Konfiguration löschen; Vorlage und erzeugte"
                + " Präsentationen bleiben erhalten."));
        RibbonGroup.large(saveButton, tr("Speichern"), Feather.SAVE);
        saveButton.getStyleClass().add("primary");
        RibbonGroup.tip(saveButton, tr("Speichern"), tr("Strg+S"), tr("Änderungen an der Präsentation speichern."));
        RibbonGroup.small(discardButton, tr("Verwerfen"), Feather.ROTATE_CCW);
        RibbonGroup.tip(discardButton, tr("Änderungen verwerfen"), null,
                tr("Zum zuletzt gespeicherten Stand zurückkehren."));
        RibbonGroup.large(checkButton, tr("Prüfen"), Feather.CHECK_SQUARE);
        RibbonGroup.tip(checkButton, tr("Prüfen"), null,
                tr("Konfiguration, Vorlage und Datenquellen auf Fehler prüfen."));

        Button addBinding = RibbonGroup.large("ctx-addBinding", tr("Neues Binding"), Feather.LINK,
                () -> addBinding(null));
        Button remove = RibbonGroup.small("ctx-removeBinding", tr("Entfernen"), Feather.TRASH_2, this::removeBinding);
        Button up = RibbonGroup.small("ctx-moveUp", tr("Nach oben"), Feather.ARROW_UP, () -> move(-1));
        Button down = RibbonGroup.small("ctx-moveDown", tr("Nach unten"), Feather.ARROW_DOWN, () -> move(1));
        for (Button b : List.of(remove, up, down)) {
            b.disableProperty().bind(bindingTable.getSelectionModel().selectedItemProperty().isNull());
        }
        RibbonGroup.tip(up, tr("Nach oben"), null, tr("Bindings werden in dieser Reihenfolge ausgeführt."));
        Button test = RibbonGroup.large("ctx-testQuery", tr("Abfrage testen"), Feather.PLAY_CIRCLE, this::testQuery);
        test.disableProperty().bind(bindingTable.getSelectionModel().selectedItemProperty().isNull());
        RibbonGroup.tip(test, tr("Abfrage testen"), null, tr("Abfrage des gewählten Bindings mit den Testwerten"
                + " ausführen und das Ergebnis anzeigen."));
        Button shapes = RibbonGroup.large("ctx-shapes", tr("Shapes der Vorlage"), Feather.LAYERS,
                () -> tabs.getSelectionModel().select(2));
        Button slides = RibbonGroup.large("ctx-preview", tr("Folienvorschau"), Feather.IMAGE,
                () -> tabs.getSelectionModel().select(previewTab));
        List<RibbonGroup> toolGroups = List.of(
                new RibbonGroup(tr("Binding"), addBinding, RibbonGroup.stack(remove, up, down)),
                new RibbonGroup(tr("Abfrage"), test),
                new RibbonGroup(tr("Anlegen aus"), shapes, slides));
        bindingTools = new Ribbon.Tab("ribbon-bindingtools", tr("Bindingtools"), () -> toolGroups);
        tabs.getSelectionModel().selectedItemProperty().addListener((o, a, tab) -> updateContextualTabs());
        tabs.disabledProperty().addListener((o, a, d) -> updateContextualTabs());
        editor.visibleProperty().addListener((o, a, d) -> updateContextualTabs());

        Button undoButton = RibbonGroup.small("ribbonUndo", tr("Rückgängig"), Feather.CORNER_UP_LEFT, this::undo);
        undoButton.disableProperty().bind(canUndo.not());
        RibbonGroup.tip(undoButton, tr("Rückgängig"), tr("Strg+Z"),
                tr("Letzte Änderung an der Präsentation zurücknehmen."));
        Button redoButton = RibbonGroup.small("ribbonRedo", tr("Wiederholen"), Feather.CORNER_UP_RIGHT, this::redo);
        redoButton.disableProperty().bind(canRedo.not());
        RibbonGroup.tip(redoButton, tr("Wiederholen"), tr("Strg+Y"), tr("Rückgängig gemachte Änderung wiederholen."));
        undoPause.setOnFinished(e -> commitUndoStep());
        return List.of(
                new RibbonGroup(tr("Präsentation"), addButton, RibbonGroup.stack(duplicateButton, deleteButton)),
                new RibbonGroup(tr("Speichern"), saveButton, RibbonGroup.stack(discardButton, undoButton, redoButton)),
                new RibbonGroup(tr("Prüfen"), checkButton));
    }

    /** „Bindingtools“ nur, solange der Reiter Bindings einer gültigen Präsentation offen ist. */
    private void updateContextualTabs() {
        boolean show = bindingTools != null && editor.isVisible() && !tabs.isDisabled()
                && "tab-bindings".equals(tabs.getSelectionModel().getSelectedItem() != null
                ? tabs.getSelectionModel().getSelectedItem().getId() : null);
        if (show && contextualTabs.isEmpty()) {
            contextualTabs.setAll(bindingTools);
        } else if (!show && !contextualTabs.isEmpty()) {
            contextualTabs.clear();
        }
    }

    @Override
    public List<RibbonGroup> ribbonGroups() {
        return ribbonGroups;
    }

    @Override
    public javafx.collections.ObservableList<Ribbon.Tab> contextualTabs() {
        return contextualTabs;
    }

    @Override
    public javafx.beans.value.ObservableValue<String> status() {
        return javafx.beans.binding.Bindings.when(dirty).then(tr("Ungespeicherte Änderungen"))
                .otherwise(StatusBar.ready());
    }

    @Override
    public javafx.beans.value.ObservableValue<String> detail() {
        return selection;
    }

    @Override
    public void refresh() {
        schema.clear();
        if (!dirty.get()) {
            reloadList(current != null ? current.id() : null);
        }
        refreshSources();
    }

    @Override
    public boolean isDirty() {
        return dirty.get();
    }

    @Override
    public String unsavedLabel() {
        return tr("Präsentation „%s“", currentName());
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
        if (deleteButton.isDisabled()) {
            return false;
        }
        delete();
        return true;
    }

    /** F2: Reiter „Allgemein“, Namensfeld markiert. */
    @Override
    public boolean rename() {
        if (current == null || !current.isValid()) {
            return false;
        }
        tabs.getSelectionModel().select(0);
        name.requestFocus();
        name.selectAll();
        return true;
    }

    void setOnOpenLibrary(java.util.function.Consumer<String> action) {
        onOpenLibrary = action == null ? ref -> { } : action;
    }

    /**
     * Öffnet eine Präsentation (Rückfrage bei ungespeicherten Änderungen) und zeigt das Binding des Shapes;
     * ohne Shape den Reiter „Allgemein“ (Prüfregeln, Serienlauf).
     */
    void openAt(String presentationId, String shape) {
        if ((current == null || !current.id().equals(presentationId)) && !leaveAllowed()) {
            return;
        }
        int index = 0;
        if (shape != null) {
            try {
                var bindings = workspace.loadPresentation(presentationId).config().bindings();
                for (int i = 0; i < bindings.size(); i++) {
                    if (shape.equals(bindings.get(i).shape())) {
                        index = i;
                        break;
                    }
                }
            } catch (ConfigException e) {
                // fehlerhafte Konfiguration: open() zeigt den Fehler
            }
        }
        if (current == null || !current.id().equals(presentationId) || !dirty.get()) {
            reloadList(presentationId, index, "");
        } else if (shape != null && index < bindingTable.getItems().size()) {
            bindingTable.getSelectionModel().select(index);
        }
        tabs.getSelectionModel().select(shape != null ? 1 : 0);
    }

    /** Name der geöffneten Präsentation (für Rückfragen). */
    String currentName() {
        return current != null ? current.displayName() : "";
    }

    // --- Liste --------------------------------------------------------------------------------

    private Node buildList() {
        list.setId("presentationEditorList");
        // PPTX-Datei aus dem Explorer auf die Liste ziehen: neue Präsentation mit dieser Vorlage
        list.setOnDragOver(e -> {
            if (droppedTemplate(e.getDragboard()).isPresent()) {
                e.acceptTransferModes(javafx.scene.input.TransferMode.COPY);
                e.consume();
            }
        });
        list.setOnDragDropped(e -> {
            Optional<Path> file = droppedTemplate(e.getDragboard());
            e.setDropCompleted(file.isPresent());
            e.consume();
            if (file.isPresent() && leaveAllowed()) {
                javafx.application.Platform.runLater(() -> createFrom(file));
            }
        });
        list.setPlaceholder(Ui.emptyHint(Feather.FILE_TEXT, tr("Keine Präsentationen")));
        list.setCellFactory(v -> new ListCell<>() {
            {
                setPrefWidth(0);
            }

            @Override
            protected void updateItem(PresentationEntry item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                    return;
                }
                Label n = new Label(item.displayName());
                Label sub = new Label(item.isValid()
                        ? tr("%d Bindings", item.presentation().config().bindings().size())
                        : tr("Konfiguration fehlerhaft"));
                sub.getStyleClass().addAll(Styles.TEXT_SMALL, item.isValid() ? Styles.TEXT_MUTED : Styles.DANGER);
                HBox row = new HBox(10, Icons.of(item.isValid() ? Feather.FILE_TEXT : Feather.ALERT_CIRCLE),
                        new VBox(2, n, sub));
                row.setAlignment(Pos.CENTER_LEFT);
                setText(null);
                setGraphic(row);
            }
        });
        list.getSelectionModel().selectedItemProperty().addListener((obs, old, sel) -> {
            if (switching || sel == current) {
                return;
            }
            if (!leaveAllowed()) {
                switching = true;
                list.getSelectionModel().select(old);
                switching = false;
                return;
            }
            // nach „Speichern“ ist die Liste neu geladen: Ziel über die ID wieder auswählen
            PresentationEntry target = sel == null ? null : list.getItems().stream()
                    .filter(e -> e.id().equals(sel.id())).findFirst().orElse(null);
            switching = true;
            list.getSelectionModel().select(target);
            switching = false;
            open(target);
        });

        addButton.setId("addPresentation");
        addButton.setOnAction(e -> create());
        duplicateButton.setId("duplicatePresentation");
        duplicateButton.setOnAction(e -> duplicate());
        deleteButton.setId("deletePresentation");
        deleteButton.setOnAction(e -> delete());
        duplicateButton.disableProperty().bind(list.getSelectionModel().selectedItemProperty().isNull());
        deleteButton.disableProperty().bind(list.getSelectionModel().selectedItemProperty().isNull());
        var newItem = Ui.menuItem("menu-newPresentation", tr("Neue Präsentation …"), Feather.FILE_PLUS,
                this::create);
        var renameItem = Ui.menuItem("menu-renamePresentation", tr("Umbenennen"), Feather.EDIT_3, this::rename);
        var duplicateItem = Ui.menuItem("menu-duplicatePresentation", tr("Duplizieren …"), Feather.COPY,
                this::duplicate);
        var deleteItem = Ui.menuItem("menu-deletePresentation", tr("Löschen"), Feather.TRASH_2, this::delete);
        Ui.contextMenu(list, () -> {
            boolean none = list.getSelectionModel().getSelectedItem() == null;
            renameItem.setDisable(none || current == null || !current.isValid());
            duplicateItem.setDisable(none);
            deleteItem.setDisable(none);
        }, newItem, new javafx.scene.control.SeparatorMenuItem(), renameItem, duplicateItem, deleteItem);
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

        Label heading = new Label(tr("Präsentationen"));
        heading.getStyleClass().add(Styles.TITLE_4);
        VBox left = new VBox(10, heading, list);
        left.getStyleClass().add("list-panel");
        left.setPadding(new Insets(24, 12, 24, 16));
        left.setMinWidth(200);
        left.setMaxWidth(340);
        VBox.setVgrow(list, Priority.ALWAYS);
        return left;
    }

    private void reloadList(String selectId) {
        reloadList(selectId, 0, "");
    }

    /** Lädt die Liste neu und öffnet die Präsentation mit dem Binding an der Position und dem Filtertext. */
    private void reloadList(String selectId, int bindingIndex, String filter) {
        switching = true;
        try {
            list.setItems(FXCollections.observableArrayList(workspace.presentations()));
        } catch (IOException e) {
            list.setItems(FXCollections.observableArrayList());
            showBanner(tr("Präsentationen nicht lesbar: %s", e.getMessage()), Styles.DANGER);
        }
        Optional<PresentationEntry> select = list.getItems().stream().filter(e -> e.id().equals(selectId)).findFirst()
                .or(() -> list.getItems().stream().findFirst());
        select.ifPresent(e -> list.getSelectionModel().select(e));
        switching = false;
        open(select.orElse(null), bindingIndex, filter);
    }

    private void create() {
        if (!leaveAllowed()) {
            return;
        }
        Optional<Path> template = dialogs.chooseFile(tr("Vorlage wählen"), tr("PowerPoint-, Excel- oder Word-Vorlage"),
                "*.pptx", "*.potx", "*.xlsx", "*.xltx", "*.docx", "*.dotx");
        if (template.isEmpty()) {
            return;
        }
        createFrom(template);
    }

    private static Optional<Path> droppedTemplate(javafx.scene.input.Dragboard board) {
        return board.hasFiles() ? board.getFiles().stream().map(java.io.File::toPath)
                .filter(f -> f.getFileName().toString().toLowerCase(java.util.Locale.ROOT).matches(".*\\.(p[op]tx|xl[st]x|do[ct]x)"))
                .findFirst() : Optional.empty();
    }

    /** Neue Präsentation aus einer Vorlage (auch per Drag &amp; Drop einer PPTX-Datei auf die Liste). */
    void createFrom(Optional<Path> template) {
        String suggested = template.get().getFileName().toString().replaceFirst("(?i)\\.p[op]tx$", "").replace('_', ' ');
        Optional<String> newName = dialogs.askText(tr("Neue Präsentation"), tr("Name:"), suggested);
        if (newName.isEmpty()) {
            return;
        }
        try {
            String id = workspace.createPresentation(newName.get(), template.get());
            dirty.set(false);
            reloadList(id);
            toasts.success(tr("Präsentation angelegt. Bindings unter „Shapes der Vorlage“ oder in der"
                    + " Folienvorschau anlegen."));
        } catch (IOException | IllegalArgumentException e) {
            showBanner(tr("Präsentation nicht angelegt: %s", e.getMessage()), Styles.DANGER);
        }
    }

    private void duplicate() {
        if (!leaveAllowed()) {
            return;
        }
        PresentationEntry entry = list.getSelectionModel().getSelectedItem();
        dialogs.askText(tr("Präsentation duplizieren"), tr("Name der Kopie:"), tr("%s (Kopie)", entry.displayName()))
                .ifPresent(n -> {
                    try {
                        String id = workspace.duplicatePresentation(entry.id(), n);
                        dirty.set(false);
                        reloadList(id);
                    } catch (IOException | ConfigException e) {
                        showBanner(tr("Kopie nicht angelegt: %s", e.getMessage()), Styles.DANGER);
                    }
                });
    }

    private void delete() {
        PresentationEntry entry = list.getSelectionModel().getSelectedItem();
        if (!dialogs.confirm(tr("Präsentation „%s“ löschen?", entry.displayName()),
                tr("Die Konfiguration wird gelöscht. Vorlage und bereits erzeugte Präsentationen bleiben erhalten."),
                tr("Löschen"))) {
            return;
        }
        try {
            workspace.deletePresentation(entry.id());
            dirty.set(false);
            reloadList(null);
        } catch (IOException e) {
            showBanner(tr("Löschen fehlgeschlagen: %s", e.getMessage()), Styles.DANGER);
        }
    }

    /** Rückfrage wie in Office, wenn die geöffnete Präsentation ungespeicherte Änderungen hat. */
    private boolean leaveAllowed() {
        if (!dirty.get()) {
            return true;
        }
        return switch (dialogs.askSave(tr("Möchten Sie die Änderungen an „%s“ speichern?", current != null
                ? current.displayName() : ""), tr("Wenn Sie nicht speichern, gehen die Änderungen verloren."))) {
            case SAVE -> save();
            case DONT_SAVE -> true;
            case CANCEL -> false;
        };
    }

    // --- Editor -------------------------------------------------------------------------------

    private Node buildEditor() {
        title.setId("editorTitle");
        editorSubtitle.setId("editorSubtitle");

        saveButton.setId("savePresentation");
        saveButton.disableProperty().bind(dirty.not());
        saveButton.setOnAction(e -> save());
        discardButton.setId("discardPresentation");
        discardButton.disableProperty().bind(dirty.not());
        discardButton.setOnAction(e -> open(current));
        checkButton.setId("checkPresentation");
        checkButton.disableProperty().bind(editor.visibleProperty().not().or(tabs.disabledProperty()));
        checkButton.setOnAction(e -> showProblems(problems(), false));
        Label unsaved = new Label(tr("Ungespeicherte Änderungen"));
        unsaved.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.WARNING);
        unsaved.visibleProperty().bind(dirty);
        unsaved.managedProperty().bind(dirty);
        HBox header = Ui.pageHeader(title, new VBox(2, editorSubtitle, unsaved));

        banner.setId("presentationBanner");
        Ui.wrap(banner);
        banner.setMaxWidth(Double.MAX_VALUE);
        // Lange Prüfergebnisse scrollen in der Leiste, statt den Editor darunter zusammenzudrücken
        ScrollPane bannerScroll = new ScrollPane(banner);
        bannerScroll.setId("presentationBannerScroll");
        bannerScroll.setFitToWidth(true);
        bannerScroll.setMaxHeight(BANNER_MAX_HEIGHT);
        bannerScroll.setMinHeight(Region.USE_PREF_SIZE);
        bannerScroll.prefHeightProperty().bind(Bindings.min(BANNER_MAX_HEIGHT, banner.heightProperty().add(2)));
        bannerScroll.getStyleClass().addAll(Tweaks.EDGE_TO_EDGE, "banner-scroll");
        bannerScroll.visibleProperty().bind(banner.visibleProperty());
        bannerScroll.managedProperty().bind(banner.managedProperty());
        hideBanner();

        Tab general = new Tab(tr("Allgemein"), buildGeneral());
        Tab bindings = new Tab(tr("Bindings"), buildBindings());
        Tab shapesTab = new Tab(tr("Shapes der Vorlage"), buildShapes());
        previewTab = new Tab(tr("Folienvorschau"), buildPreview());
        Tab colorsTab = new Tab(tr("Farben"), buildColors());
        colorsTab.setId("tab-colors");
        general.setId("tab-general");
        bindings.setId("tab-bindings");
        shapesTab.setId("tab-shapes");
        previewTab.setId("tab-preview");
        tabs.getTabs().setAll(general, bindings, shapesTab, previewTab, colorsTab);
        tabs.getSelectionModel().selectedItemProperty().addListener((o, a, tab) -> {
            if (tab == previewTab) {
                showSlide(previewSlide);
            }
        });
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);

        VBox tabCard = new VBox(tabs);
        tabCard.getStyleClass().addAll("card", "card-tabs");
        VBox.setVgrow(tabs, Priority.ALWAYS);
        editor.getChildren().setAll(header, bannerScroll, tabCard);
        VBox.setVgrow(tabCard, Priority.ALWAYS);
        Button create = new Button(tr("Präsentation anlegen"), Icons.of(Feather.PLUS));
        create.setId("emptyCreatePresentation");
        create.setOnAction(e -> create());
        emptyState.getChildren().setAll(Ui.emptyState(Feather.FILE_PLUS, tr("Noch keine Präsentation"),
                tr("Eine PowerPoint-Vorlage wählen, deren Shapes im Auswahlbereich (Alt+F10) benannt sind. Danach "
                        + "lassen sich die Shapes mit Abfragen verbinden."), create));
        emptyState.setAlignment(Pos.CENTER);
        VBox.setVgrow(emptyState, Priority.ALWAYS);

        VBox page = new VBox(editor, emptyState);
        page.getStyleClass().addAll("page", "content-area");
        VBox.setVgrow(editor, Priority.ALWAYS);
        return page;
    }

    private void open(PresentationEntry entry) {
        open(entry, 0, "");
    }

    private void open(PresentationEntry entry, int bindingIndex, String filter) {
        current = entry;
        selection.set(entry == null ? "" : entry.displayName());
        hideBanner();
        boolean show = entry != null;
        editor.setVisible(show);
        editor.setManaged(show);
        emptyState.setVisible(!show);
        emptyState.setManaged(!show);
        dirty.set(false);
        queryFiles.clear();
        schema.clear();
        if (entry == null) {
            model = null;
            return;
        }
        settings.setLastPresentation(entry.id());
        title.setText(entry.displayName());
        editorSubtitle.setText(entry.isValid() ? tr("Vorlage %s  ·  %d Bindings",
                entry.presentation().templatePath().getFileName(), entry.presentation().config().bindings().size())
                : tr("Konfiguration fehlerhaft"));
        if (!entry.isValid()) {
            model = null;
            tabs.setDisable(true);
            showBanner(tr("Konfiguration fehlerhaft und nicht im Editor bearbeitbar: %s\nDatei: %s", entry.error(),
                    entry.file()), Styles.DANGER);
            return;
        }
        tabs.setDisable(false);
        model = PresentationModel.of(entry.presentation().config());
        loadedStamp = FileStamps.of(entry.file());
        if (!keepHistory) {
            undoStack.clear();
            redoStack.clear();
        }
        keepHistory = false;
        lastSnapshot = model.toConfig();
        savedSnapshot = lastSnapshot;
        updateUndoState();
        loadShapes();
        bindingFilter.setText(filter);
        showModel(bindingIndex);
        Binding shown = bindingTable.getSelectionModel().getSelectedItem();
        if (shown != null) {
            bindingTable.scrollTo(shown);
        }
    }

    /** Überträgt das Modell in alle Reiter; wählt das Binding an der Position (sofern vorhanden). */
    private void showModel(int bindingIndex) {
        updating = true;
        name.setText(model.name);
        output.setText(model.output);
        locale.setValue(model.locale == null ? "" : model.locale);
        templateLabel.setText(templateText());
        docTitle.setText(model.title == null ? "" : model.title);
        docSubject.setText(model.subject == null ? "" : model.subject);
        docAuthor.setText(model.author == null ? "" : model.author);
        docKeywords.setText(model.keywords == null ? "" : model.keywords);
        docCategory.setText(model.category == null ? "" : model.category);
        docStatus.setText(model.status == null ? "" : model.status);
        docCustom.setText(String.join("\n", model.customProperties));
        markFinal.setSelected(model.markFinal);
        passwordEnv.setText(model.passwordEnv == null ? "" : model.passwordEnv);
        presentationColors.setValue(model.colors);
        updating = false;
        rebuildParameters();
        rebuildChecks();
        rebuildAppend();
        showSeries();
        visibleBindings = new FilteredList<>(model.bindings, bindingPredicate());
        visibleBindings.addListener((javafx.collections.ListChangeListener<Binding>) c -> updateFilterCount());
        bindingTable.setItems(visibleBindings);
        updateFilterCount();
        refreshSources();
        bindingTable.getSelectionModel().clearSelection();
        if (!model.bindings.isEmpty()) {
            Binding wanted = model.bindings.get(Math.max(0, Math.min(bindingIndex, model.bindings.size() - 1)));
            if (visibleBindings.contains(wanted)) {
                bindingTable.getSelectionModel().select(wanted);
            } else if (!visibleBindings.isEmpty()) {
                bindingTable.getSelectionModel().select(0);
            } else {
                showBinding(null);
            }
        } else {
            showBinding(null);
        }
        shapeTable.setItems(FXCollections.observableArrayList(shapes));
        updateOutputPreview();
        resetPreview(current.presentation().baseDir().resolve(model.template == null ? "" : model.template)
                .normalize());
    }

    private void changed() {
        if (!updating && model != null) {
            dirty.set(true);
            undoPause.playFromStart();
        }
    }

    /** Änderung an der Struktur (Binding, Parameter, Prüfregel hinzugefügt, entfernt, verschoben): eigener Schritt. */
    private void structuralChanged() {
        changed();
        commitUndoStep();
    }

    /** Hält den aktuellen Stand als Schritt fest, wenn er sich seit dem letzten geändert hat. */
    private void commitUndoStep() {
        undoPause.stop();
        if (model == null) {
            return;
        }
        PresentationConfig now = model.toConfig();
        if (!now.equals(lastSnapshot)) {
            undoStack.push(lastSnapshot);
            while (undoStack.size() > UNDO_LIMIT) {
                undoStack.removeLast();
            }
            redoStack.clear();
            lastSnapshot = now;
        }
        updateUndoState();
    }

    private void updateUndoState() {
        canUndo.set(!undoStack.isEmpty() || undoPause.getStatus() == javafx.animation.Animation.Status.RUNNING);
        canRedo.set(!redoStack.isEmpty());
    }

    @Override
    public boolean undo() {
        commitUndoStep();
        if (model == null || undoStack.isEmpty()) {
            return false;
        }
        redoStack.push(lastSnapshot);
        restore(undoStack.pop());
        return true;
    }

    @Override
    public boolean redo() {
        commitUndoStep();
        if (model == null || redoStack.isEmpty()) {
            return false;
        }
        undoStack.push(lastSnapshot);
        restore(redoStack.pop());
        return true;
    }

    private void restore(PresentationConfig config) {
        int shown = bindingTable.getSelectionModel().getSelectedIndex();
        int selected = shown < 0 ? 0 : visibleBindings.getSourceIndex(shown);
        model = PresentationModel.of(config);
        lastSnapshot = config;
        showModel(selected);
        dirty.set(!config.equals(savedSnapshot) || queryFiles.hasEdits());
        updateUndoState();
    }

    // --- Reiter Allgemein ---------------------------------------------------------------------

    private Node buildGeneral() {
        name.setId("pres-name");
        output.setId("pres-output");
        name.textProperty().addListener((o, a, v) -> {
            if (model != null && !updating) {
                model.name = v;
                changed();
            }
        });
        output.textProperty().addListener((o, a, v) -> {
            if (model != null && !updating) {
                model.output = v;
                changed();
            }
            updateOutputPreview();
        });
        locale.setId("pres-locale");
        locale.setEditable(true);
        locale.setPromptText(tr("Standard: de-DE"));
        locale.setTooltip(new Tooltip(tr("Sprache und Land für Zahlen und Datumswerte, z. B. de-AT oder en-GB")));
        locale.valueProperty().addListener((o, a, v) -> {
            if (model != null && !updating) {
                model.locale = v == null || v.isBlank() ? null : v.strip();
                changed();
            }
        });
        templateLabel.setId("pres-template");
        Button replace = new Button(tr("Vorlage ersetzen …"), Icons.of(Feather.UPLOAD));
        replace.setId("replaceTemplate");
        replace.setOnAction(e -> replaceTemplate());
        outputPreview.setId("outputPreview");
        outputPreview.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(10);
        grid.getColumnConstraints().addAll(new ColumnConstraints(160), new ColumnConstraints(200, 460, 700));
        grid.addRow(0, new Label(tr("Name")), name);
        HBox templateRow = new HBox(10, templateLabel, replace);
        templateRow.setAlignment(Pos.CENTER_LEFT);
        grid.addRow(1, new Label(tr("Vorlage")), templateRow);
        grid.addRow(2, new Label(tr("Ausgabedatei")), new VBox(4, output, outputPreview));
        grid.addRow(3, new Label(tr("Zahlen- und Datumsformat")), locale);

        Label paramTitle = new Label(tr("Laufparameter"));
        paramTitle.getStyleClass().add(Styles.TITLE_4);
        Label paramHint = new Label(
                tr("Parameter stehen in Abfragen als :name und in Texten als {name} zur Verfügung. Der "
                        + "Vorschlagswert füllt das Laufformular vor und gilt auf der Kommandozeile, wenn kein Wert "
                        + "angegeben ist; Datum auch relativ, z. B. monatsende(-1) oder jahresende(-1)."));
        paramHint.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
        Button addParam = new Button(tr("Parameter hinzufügen"), Icons.of(Feather.PLUS));
        addParam.setId("addParameter");
        addParam.setOnAction(e -> {
            commitUndoStep();
            model.parameters.add(new Parameter("parameter" + (model.parameters.size() + 1), ParameterType.STRING));
            rebuildParameters();
            structuralChanged();
        });

        Label checkTitle = new Label(tr("Prüfregeln"));
        checkTitle.getStyleClass().add(Styles.TITLE_4);
        Label checkHint = new Label(tr("Jede Zeile, die die Abfrage liefert, ist ein Befund (ohne Zeilen"
                + " bestanden). Blockierende Prüfungen verhindern den Lauf, die übrigen erscheinen als Warnung im"
                + " Protokoll."));
        checkHint.setWrapText(true);
        checkHint.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
        Button addCheck = new Button(tr("Prüfregel hinzufügen"), Icons.of(Feather.PLUS));
        addCheck.setId("addCheck");
        addCheck.setOnAction(e -> {
            PresentationModel.Check k = new PresentationModel.Check();
            k.name = tr("Prüfung %d", model.checks.size() + 1);
            commitUndoStep();
            model.checks.add(k);
            rebuildChecks();
            structuralChanged();
        });

        Label appendTitle = new Label(tr("Folien anhängen"));
        appendTitle.getStyleClass().add(Styles.TITLE_4);
        Label appendHint = new Label(tr("Folien aus anderen PowerPoint-Dateien werden am Ende angehängt, z. B. "
                + "Disclaimer oder Anhang. Auswahl wie 1-3,5; leer = alle Folien."));
        appendHint.setWrapText(true);
        appendHint.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
        Button addAppend = new Button(tr("Datei anhängen …"), Icons.of(Feather.PLUS));
        addAppend.setId("addAppend");
        addAppend.setOnAction(e -> dialogs.chooseFile(tr("Folien anhängen"), tr("PowerPoint-Präsentationen"),
                "*.pptx").ifPresent(file -> {
                    commitUndoStep();
                    model.append.add(new com.pptupdater.core.config.AppendConfig(relativeToConfig(file), null));
                    rebuildAppend();
                    structuralChanged();
                }));

        Label docTitleLabel = new Label(tr("Dokument"));
        docTitleLabel.getStyleClass().add(Styles.TITLE_4);
        Label docHint = new Label(tr("Eigenschaften der erzeugten Datei (in PowerPoint unter Datei → Informationen), "
                + "mit Platzhaltern wie {stichtag}; leer = wie in der Vorlage."));
        docHint.setWrapText(true);
        docHint.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
        GridPane docGrid = form();
        int docRow = 0;
        for (var field : List.of(
                java.util.Map.entry(tr("Titel"), docTitle), java.util.Map.entry(tr("Thema"), docSubject),
                java.util.Map.entry(tr("Autor"), docAuthor), java.util.Map.entry(tr("Stichwörter"), docKeywords),
                java.util.Map.entry(tr("Kategorie"), docCategory), java.util.Map.entry(tr("Status"), docStatus))) {
            docGrid.addRow(docRow++, new Label(field.getKey()), field.getValue());
        }
        docCustom.setPrefRowCount(2);
        docCustom.setPromptText(tr("benutzerdefiniert, „Name = Wert“ je Zeile, z. B.\nStichtag = {stichtag}"));
        docGrid.addRow(docRow++, new Label(tr("Eigene Eigenschaften")), docCustom);
        markFinal.setText(tr("Als abgeschlossen kennzeichnen (PowerPoint öffnet schreibgeschützt)"));
        docGrid.add(markFinal, 1, docRow++);
        passwordEnv.setPromptText(tr("optional: Umgebungsvariable mit dem Kennwort, z. B. PPT_REPORT_PASSWORD"));
        docGrid.addRow(docRow, new Label(tr("Kennwortschutz")), passwordEnv);
        docTitle.setId("doc-title");
        docSubject.setId("doc-subject");
        docAuthor.setId("doc-author");
        docKeywords.setId("doc-keywords");
        docCategory.setId("doc-category");
        docStatus.setId("doc-status");
        docCustom.setId("doc-custom");
        markFinal.setId("doc-markFinal");
        passwordEnv.setId("doc-passwordEnv");
        docTitle.textProperty().addListener((o, a, v) -> general(m -> m.title = v));
        docSubject.textProperty().addListener((o, a, v) -> general(m -> m.subject = v));
        docAuthor.textProperty().addListener((o, a, v) -> general(m -> m.author = v));
        docKeywords.textProperty().addListener((o, a, v) -> general(m -> m.keywords = v));
        docCategory.textProperty().addListener((o, a, v) -> general(m -> m.category = v));
        docStatus.textProperty().addListener((o, a, v) -> general(m -> m.status = v));
        docCustom.textProperty().addListener((o, a, v) -> general(m -> m.customProperties =
                new ArrayList<>(PresentationModel.lines(v))));
        markFinal.selectedProperty().addListener((o, a, v) -> general(m -> m.markFinal = v));
        passwordEnv.textProperty().addListener((o, a, v) -> general(m -> m.passwordEnv = v));

        VBox box = new VBox(16, grid, new VBox(6, paramTitle, paramHint), parameterRows, addParam, buildSeries(),
                new VBox(6, checkTitle, checkHint), checkRows, addCheck,
                new VBox(6, appendTitle, appendHint), appendRows, addAppend,
                new VBox(6, docTitleLabel, docHint), docGrid);
        box.setPadding(new Insets(16, 4, 16, 4));
        ScrollPane scroll = new ScrollPane(box);
        scroll.setId("generalScroll");
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add(Tweaks.EDGE_TO_EDGE);
        return scroll;
    }

    /** Reiter Farben: eigene CI-Farben der Präsentation, Vorschau mit den zentralen. */
    private Node buildColors() {
        Label hint = new Label(tr("Die CI-Farben aus farben.json gelten auch für diese Präsentation. Hier lassen "
                + "sie sich ergänzen oder übersteuern; was leer bleibt, kommt aus farben.json. In Auswahllisten und "
                + "Vorschau sind beide zusammen zu sehen."));
        hint.setWrapText(true);
        hint.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
        VBox box = new VBox(16, hint, presentationColors);
        box.setPadding(new Insets(16, 4, 16, 4));
        ScrollPane scroll = new ScrollPane(box);
        scroll.setId("colorsScroll");
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add(Tweaks.EDGE_TO_EDGE);
        return scroll;
    }

    /** Änderung an den allgemeinen Angaben ins Modell übernehmen. */
    private void general(java.util.function.Consumer<PresentationModel> change) {
        if (model != null && !updating) {
            change.accept(model);
            changed();
        }
    }

    /** Pfad relativ zum Ordner der Konfiguration, wenn möglich (bleibt beim Verschieben des Arbeitsverzeichnisses gültig). */
    private String relativeToConfig(java.nio.file.Path file) {
        try {
            java.nio.file.Path base = current.presentation().baseDir().toAbsolutePath().normalize();
            return base.relativize(file.toAbsolutePath().normalize()).toString().replace('\\', '/');
        } catch (IllegalArgumentException e) {
            return file.toAbsolutePath().toString();
        }
    }

    private void rebuildAppend() {
        appendRows.getChildren().clear();
        for (int i = 0; i < model.append.size(); i++) {
            int index = i;
            var a = model.append.get(i);
            TextField file = new TextField(a.file());
            file.setId("append-file-" + i);
            file.setPrefWidth(320);
            TextField slides = new TextField(a.slides() == null ? "" : a.slides());
            slides.setId("append-slides-" + i);
            slides.setPromptText(tr("alle Folien"));
            slides.setPrefWidth(120);
            Runnable store = () -> {
                if (!updating) {
                    model.append.set(index, new com.pptupdater.core.config.AppendConfig(file.getText().strip(),
                            PresentationModel.blank(slides.getText())));
                    changed();
                }
            };
            file.textProperty().addListener((o, x, v) -> store.run());
            slides.textProperty().addListener((o, x, v) -> store.run());
            Button remove = new Button(null, Icons.of(Feather.X));
            remove.setId("append-remove-" + i);
            remove.getStyleClass().addAll(Styles.BUTTON_ICON, Styles.FLAT);
            remove.setOnAction(e -> {
                commitUndoStep();
                model.append.remove(index);
                rebuildAppend();
                structuralChanged();
            });
            HBox row = new HBox(8, file, new Label(tr("Folien")), slides, remove);
            row.setAlignment(Pos.CENTER_LEFT);
            appendRows.getChildren().add(row);
        }
    }

    // --- Serienlauf (F20) ----------------------------------------------------------------------

    private Node buildSeries() {
        Label title = new Label(tr("Serienlauf"));
        title.getStyleClass().add(Styles.TITLE_4);
        Label hint = new Label(tr("Erzeugt in einem Lauf eine Präsentation je Wert, z. B. ein Deck je Fonds. Der "
                + "Parameter muss im Namen der Ausgabedatei vorkommen. Die Werte liefert die erste Spalte der "
                + "Abfrage oder die feste Liste."));
        hint.setWrapText(true);
        hint.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
        seriesEnabled.setId("series-enabled");
        seriesParameter.setId("series-parameter");
        seriesSource.setId("series-source");
        seriesQuery = new QuerySourceEditor("series-query", 3, "series", queryHost,
                () -> PresentationModel.blank(seriesSource.getValue()), () -> tr("serie"));
        seriesQuery.setPromptText("SELECT fund_id FROM fund ORDER BY fund_id");
        seriesQuery.setOnChange(this::seriesChanged);
        seriesValues.setId("series-values");
        seriesValues.setPrefRowCount(3);
        seriesValues.setPromptText(tr("alternativ: feste Werte, einer je Zeile"));
        seriesInfo.setId("series-info");
        seriesInfo.setWrapText(true);
        Button resolve = new Button(tr("Werte ermitteln"), Icons.of(Feather.LIST));
        resolve.setId("series-resolve");
        resolve.setOnAction(e -> resolveSeriesValues());

        GridPane grid = form();
        grid.addRow(0, new Label(tr("Parameter")), seriesParameter);
        grid.addRow(1, new Label(tr("Datenquelle")), seriesSource);
        grid.addRow(2, new Label(tr("Werte-Abfrage")), seriesQuery);
        grid.addRow(3, new Label(tr("oder feste Werte")), seriesValues);
        HBox resolveRow = new HBox(12, resolve, seriesInfo);
        resolveRow.setAlignment(Pos.CENTER_LEFT);
        seriesFields.getChildren().setAll(grid, resolveRow);
        seriesFields.visibleProperty().bind(seriesEnabled.selectedProperty());
        seriesFields.managedProperty().bind(seriesEnabled.selectedProperty());

        seriesEnabled.selectedProperty().addListener((o, a, v) -> seriesChanged());
        seriesParameter.valueProperty().addListener((o, a, v) -> seriesChanged());
        seriesSource.valueProperty().addListener((o, a, v) -> seriesChanged());
        seriesValues.textProperty().addListener((o, a, v) -> seriesChanged());
        return new VBox(8, title, hint, seriesEnabled, seriesFields);
    }

    /** Formular → Modell. */
    private void seriesChanged() {
        if (model == null || updating) {
            return;
        }
        boolean direct = seriesQuery.queryFile() == null && seriesQuery.libraryQuery() == null;
        model.series = seriesEnabled.isSelected()
                ? new SeriesConfig(PresentationModel.blank(seriesParameter.getValue()),
                        PresentationModel.lines(seriesValues.getText()),
                        PresentationModel.blank(seriesSource.getValue()),
                        direct ? PresentationModel.blank(seriesQuery.query()) : null,
                        seriesQuery.libraryQuery() != null ? null : seriesQuery.queryFile(),
                        seriesQuery.libraryQuery(), seriesQuery.libraryQuery() == null ? null
                        : seriesQuery.arguments())
                : null;
        seriesInfo.setText("");
        changed();
    }

    /** Modell → Formular. */
    private void showSeries() {
        updating = true;
        seriesParameter.setItems(FXCollections.observableArrayList(model.parameters.stream()
                .map(p -> p.name).filter(n -> PresentationModel.blank(n) != null).toList()));
        SeriesConfig s = model.series;
        seriesEnabled.setSelected(s != null);
        seriesParameter.setValue(s == null ? null : s.parameter());
        seriesSource.setValue(s == null || s.source() == null ? "" : s.source());
        seriesQuery.load(s == null ? null : s.query(), s == null ? null : s.queryFile(),
                s == null ? null : s.libraryQuery(), s == null ? null : s.arguments());
        seriesValues.setText(s == null ? "" : String.join("\n", s.values()));
        seriesInfo.setText("");
        updating = false;
    }

    /** Werte der Serie mit den Beispielwerten der übrigen Parameter ermitteln. */
    private void resolveSeriesValues() {
        if (model.series == null) {
            return;
        }
        Map<String, String> params = new LinkedHashMap<>();
        sampleValues().forEach((n, v) -> params.put(n, v instanceof LocalDate d ? RunView.GERMAN_DATE.format(d)
                : String.valueOf(v)));
        PresentationConfig config = model.toConfig();
        SeriesConfig s = config.series();
        if (s != null && s.hasQueryFile()) {
            // bearbeiteter, noch nicht gespeicherter Inhalt der Datei gilt
            var text = queryFiles.text(s.queryFile());
            if (text.isPresent()) {
                config = config.withSeries(new SeriesConfig(s.parameter(), s.values(), s.source(), text.get()));
            }
        }
        DataSourcesConfig ds;
        try {
            ds = testDataSources();
        } catch (ConfigException e) {
            showSeriesInfo(tr("Datenquellen fehlerhaft: %s", String.join("; ", e.problems())), false);
            return;
        }
        var request = new com.pptupdater.core.run.RunRequest(
                new com.pptupdater.core.config.LoadedPresentation(config, current.file()), ds, params,
                workspace.outputDir());
        Task<List<String>> task = new Task<>() {
            @Override
            protected List<String> call() throws Exception {
                return new SeriesRunner(new com.pptupdater.core.PptUpdater(),
                        c -> new DataSources(c, Connectors.factory(passwords))).resolveValues(request);
            }
        };
        seriesInfo.setText(tr("Werte werden ermittelt …"));
        task.setOnSucceeded(e -> {
            List<String> values = task.getValue();
            showSeriesInfo(tr("%d Wert(e): %s", values.size(), String.join(", ", values.stream().limit(20).toList())
                    + (values.size() > 20 ? ", …" : "")), !values.isEmpty());
        });
        task.setOnFailed(e -> showSeriesInfo(task.getException() instanceof com.pptupdater.core.run.RunException r
                ? String.join("; ", r.problems()) : String.valueOf(task.getException().getMessage()), false));
        executor.execute(task);
    }

    private void showSeriesInfo(String text, boolean ok) {
        seriesInfo.setText(text);
        seriesInfo.getStyleClass().removeAll(Styles.SUCCESS, Styles.DANGER);
        seriesInfo.getStyleClass().add(ok ? Styles.SUCCESS : Styles.DANGER);
    }

    private void rebuildChecks() {
        checkRows.getChildren().clear();
        List<String> ids = new ArrayList<>();
        try {
            testDataSources().datasources().forEach(ds -> ids.add(ds.id()));
        } catch (ConfigException e) {
            // Datenquellen fehlerhaft: Auswahl bleibt leer, die Prüfung meldet es
        }
        for (PresentationModel.Check k : model.checks) {
            int i = model.checks.indexOf(k);
            TextField n = new TextField(k.name);
            n.setId("check-name-" + i);
            n.setPrefWidth(260);
            n.textProperty().addListener((o, a, v) -> {
                k.name = v;
                changed();
            });
            ComboBox<String> src = new ComboBox<>(FXCollections.observableArrayList(ids));
            src.setId("check-source-" + i);
            src.setPromptText(tr("Datenquelle"));
            src.setValue(k.source);
            src.valueProperty().addListener((o, a, v) -> {
                k.source = v;
                changed();
            });
            CheckBox blocking = new CheckBox(tr("verhindert den Lauf"));
            blocking.setId("check-blocking-" + i);
            blocking.setSelected(k.blocking);
            blocking.selectedProperty().addListener((o, a, v) -> {
                k.blocking = v;
                changed();
            });
            Button remove = new Button(null, Icons.of(Feather.X));
            remove.setTooltip(new Tooltip(tr("Prüfregel entfernen")));
            remove.getStyleClass().addAll(Styles.FLAT, Styles.BUTTON_ICON);
            remove.setOnAction(e -> {
                commitUndoStep();
                model.checks.remove(k);
                rebuildChecks();
                structuralChanged();
            });
            HBox head = new HBox(8, n, src, blocking, remove);
            head.setAlignment(Pos.CENTER_LEFT);
            QuerySourceEditor body = new QuerySourceEditor("check-query-" + i, 3, "check", queryHost,
                    () -> PresentationModel.blank(k.source), () -> k.name);
            body.setPromptText(tr("SELECT … (jede gelieferte Zeile ist ein Befund)"));
            body.load(k.query, k.queryFile, k.libraryQuery, k.arguments);
            body.setOnChange(() -> {
                k.query = body.query();
                k.queryFile = body.queryFile();
                k.libraryQuery = body.libraryQuery();
                k.arguments = body.arguments();
                changed();
            });
            checkRows.getChildren().add(new VBox(6, head, body));
        }
    }

    private void rebuildParameters() {
        parameterRows.getChildren().clear();
        for (Parameter p : model.parameters) {
            TextField n = new TextField(p.name);
            n.setId("param-name-" + model.parameters.indexOf(p));
            n.setPrefWidth(200);
            n.textProperty().addListener((o, a, v) -> {
                p.name = v;
                changed();
                updateOutputPreview();
            });
            ComboBox<ParameterType> t = new ComboBox<>(FXCollections.observableArrayList(ParameterType.values()));
            t.setConverter(converter(pt -> switch (pt) {
                case DATE -> tr("Datum");
                case NUMBER -> tr("Zahl");
                case STRING -> tr("Text");
            }));
            t.setValue(p.type);
            t.valueProperty().addListener((o, a, v) -> {
                p.type = v;
                changed();
                updateOutputPreview();
            });
            TextField d = new TextField(p.defaultValue == null ? "" : p.defaultValue);
            d.setId("param-default-" + model.parameters.indexOf(p));
            d.setPrefWidth(200);
            d.setPromptText(tr("Vorschlagswert"));
            d.setTooltip(new Tooltip(tr("Vorschlagswert, z. B. E77, 31.12.2025 oder relativ monatsende(-1), "
                    + "quartalsende(-1), jahresende(-1), heute")));
            d.textProperty().addListener((o, a, v) -> {
                p.defaultValue = v;
                changed();
                updateOutputPreview();
            });
            Button remove = new Button(null, Icons.of(Feather.X));
            remove.setTooltip(new Tooltip(tr("Parameter entfernen")));
            remove.getStyleClass().addAll(Styles.FLAT, Styles.BUTTON_ICON);
            remove.setOnAction(e -> {
                commitUndoStep();
                model.parameters.remove(p);
                rebuildParameters();
                structuralChanged();
            });
            HBox row = new HBox(8, n, t, d, remove);
            row.setAlignment(Pos.CENTER_LEFT);
            parameterRows.getChildren().add(row);
        }
        rebuildTestValues();
        updateOutputPreview();
        if (model != null) {
            String selectedParam = seriesParameter.getValue();
            boolean was = updating;
            updating = true;
            seriesParameter.setItems(FXCollections.observableArrayList(model.parameters.stream()
                    .map(p -> p.name).filter(n -> PresentationModel.blank(n) != null).toList()));
            seriesParameter.setValue(selectedParam);
            updating = was;
        }
    }

    private void updateOutputPreview() {
        if (model == null || PresentationModel.blank(output.getText()) == null) {
            outputPreview.setText("");
            return;
        }
        try {
            String example = OutputNames.resolve(output.getText(), sampleValues(), new ValueFormatter());
            outputPreview.setText(tr("Beispiel: %s", example));
        } catch (IllegalArgumentException e) {
            outputPreview.setText(tr("Muster fehlerhaft: %s", e.getMessage()));
        }
    }

    /** Beispielwerte: gemerkte Laufwerte oder Standard-Stichtag bzw. Parametername. */
    private Map<String, Object> sampleValues() {
        Map<String, Object> values = new LinkedHashMap<>();
        for (Parameter p : model.parameters) {
            if (PresentationModel.blank(p.name) == null) {
                continue;
            }
            String last = RunView.suggestion(p.type, current == null ? null
                    : settings.lastParameter(current.id(), p.name).orElse(null), PresentationModel.blank(p.defaultValue));
            try {
                values.put(p.name, last != null ? p.type.parse(last)
                        : p.type == ParameterType.DATE ? RunView.defaultReportingDate(LocalDate.now())
                        : p.type == ParameterType.NUMBER ? java.math.BigDecimal.ONE : p.name);
            } catch (IllegalArgumentException e) {
                values.put(p.name, p.name);
            }
        }
        return values;
    }

    private String templateText() {
        if (current == null || model == null || model.template == null) {
            return "–";
        }
        Path path = current.presentation().baseDir().resolve(model.template).normalize();
        return Files.exists(path) ? path.getFileName().toString() : tr("%s (nicht gefunden)", path.getFileName());
    }

    private void replaceTemplate() {
        dialogs.chooseFile(tr("Neue Vorlage wählen"), tr("PowerPoint-, Excel- oder Word-Vorlage"), "*.pptx",
                "*.potx", "*.xlsx", "*.xltx", "*.docx", "*.dotx")
                .ifPresent(file -> {
            try {
                Path imported = workspace.importTemplate(file);
                model.template = workspace.relativeTemplate(imported);
                templateLabel.setText(imported.getFileName().toString());
                loadShapesFrom(imported);
                shapeTable.setItems(FXCollections.observableArrayList(shapes));
                resetPreview(imported);
                refreshShapeChoices();
                bindingTable.refresh();
                changed();
            } catch (IOException e) {
                showBanner(tr("Vorlage nicht übernommen: %s", e.getMessage()), Styles.DANGER);
            }
        });
    }

    private void loadShapes() {
        Path template = current.presentation().baseDir().resolve(model.template == null ? "" : model.template)
                .normalize();
        loadShapesFrom(template);
    }

    private void loadShapesFrom(Path template) {
        try {
            shapes = TemplateShapes.read(template);
            shapesError = null;
        } catch (IOException e) {
            shapes = List.of();
            shapesError = Files.exists(template) ? e.getMessage() : tr("Vorlage nicht gefunden: %s", template);
        }
        refreshShapeChoices();
    }

    // --- Reiter Bindings ----------------------------------------------------------------------

    private Node buildBindings() {
        bindingTable.setId("bindingTable");
        bindingTable.setRowFactory(t -> draggableRow());
        bindingTable.getStyleClass().addAll(Styles.STRIPED, Tweaks.EDGE_TO_EDGE);
        bindingTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        bindingTable.setPrefHeight(260);
        TableColumn<Binding, String> shapeCol = new TableColumn<>(tr("Shape"));
        shapeCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().shape));
        shapeCol.setMinWidth(170);
        TableColumn<Binding, String> typeCol = new TableColumn<>(tr("Typ"));
        typeCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().manual
                ? tr("%s (manuell)", typeLabel(c.getValue().type)) : typeLabel(c.getValue().type)));
        typeCol.setMinWidth(130);
        TableColumn<Binding, String> sourceCol = new TableColumn<>(tr("Datenquelle"));
        sourceCol.setCellValueFactory(c -> new SimpleStringProperty(sourceLabel(c.getValue())));
        sourceCol.setMinWidth(120);
        TableColumn<Binding, String> stateCol = new TableColumn<>(tr("In der Vorlage"));
        stateCol.setCellValueFactory(c -> new SimpleStringProperty(shapeState(c.getValue())));
        stateCol.setMinWidth(120);
        TableColumn<Binding, String> slideCol = new TableColumn<>(tr("Folie"));
        slideCol.setCellValueFactory(c -> new SimpleStringProperty(slidesOf(c.getValue()).stream()
                .map(String::valueOf).collect(Collectors.joining(", "))));
        slideCol.setMinWidth(60);
        slideCol.setMaxWidth(90);
        for (TableColumn<Binding, String> col : List.of(slideCol, shapeCol, typeCol, sourceCol, stateCol)) {
            // Reihenfolge der Tabelle = Reihenfolge der Ausführung; nicht sortierbar
            col.setSortable(false);
        }
        bindingTable.getColumns().setAll(List.of(slideCol, shapeCol, typeCol, sourceCol, stateCol));
        bindingPlaceholder = Ui.emptyHint(Feather.LINK, tr("Noch keine Bindings. Unter „Shapes der"
                + " Vorlage“, in der Folienvorschau oder mit „+“ anlegen."));
        bindingTable.setPlaceholder(bindingPlaceholder);
        bindingTable.getSelectionModel().selectedItemProperty().addListener((o, a, b) -> showBinding(b));

        Button add = new Button(null, Icons.of(Feather.PLUS));
        add.setId("addBinding");
        add.setTooltip(new Tooltip(tr("Binding hinzufügen")));
        add.setOnAction(e -> addBinding(null));
        Button remove = new Button(null, Icons.of(Feather.TRASH_2));
        remove.setId("removeBinding");
        remove.setTooltip(new Tooltip(tr("Binding entfernen")));
        remove.getStyleClass().addAll(Styles.BUTTON_OUTLINED, Styles.DANGER);
        remove.setOnAction(e -> removeBinding());
        Button up = new Button(null, Icons.of(Feather.ARROW_UP));
        up.setId("moveBindingUp");
        up.setTooltip(new Tooltip(tr("Nach oben (Reihenfolge der Ausführung)")));
        up.setOnAction(e -> move(-1));
        Button down = new Button(null, Icons.of(Feather.ARROW_DOWN));
        down.setId("moveBindingDown");
        down.setTooltip(new Tooltip(tr("Nach unten")));
        down.setOnAction(e -> move(1));
        remove.disableProperty().bind(bindingTable.getSelectionModel().selectedItemProperty().isNull());
        for (Button b : List.of(up, down)) {
            b.disableProperty().bind(bindingTable.getSelectionModel().selectedItemProperty().isNull()
                    .or(filterActive));
        }
        Label reorderHint = new Label(tr("Zum Umsortieren Filter leeren"));
        reorderHint.setId("bindingReorderHint");
        reorderHint.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
        reorderHint.visibleProperty().bind(filterActive);
        reorderHint.managedProperty().bind(filterActive);
        HBox buttons = new HBox(6, add, remove, up, down, reorderHint);
        buttons.setAlignment(Pos.CENTER_LEFT);

        HBox filterRow = new HBox(8, buildBindingFilter(), bindingFilterCount);
        filterRow.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(bindingFilter, Priority.ALWAYS);
        VBox list = new VBox(8, filterRow, bindingTable, buttons);
        list.setPadding(new Insets(12, 4, 8, 4));
        list.setMinHeight(200);
        bindingTable.setMinHeight(100);
        VBox.setVgrow(bindingTable, Priority.ALWAYS);

        buildBindingEditor();
        VBox box = new VBox(10, bindingEditor);
        box.setPadding(new Insets(8, 4, 16, 4));
        ScrollPane scroll = new ScrollPane(box);
        scroll.setId("bindingScroll");
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add(Tweaks.EDGE_TO_EDGE);
        // Liste und Editor mit verschiebbarem Teiler: bei vielen Bindings die Liste größer ziehen
        SplitPane split = new SplitPane(list, scroll);
        split.setId("bindingSplit");
        split.setOrientation(javafx.geometry.Orientation.VERTICAL);
        split.setDividerPositions(0.45);
        return split;
    }

    /** Suchfeld für die Binding-Tabelle: Shape, Typ, Datenquelle, Abfrage oder Folie. */
    private Node buildBindingFilter() {
        bindingFilter.setId("bindingFilter");
        bindingFilter.setPromptText(tr("Bindings filtern (Shape, Typ, Datenquelle, Abfrage, Folie) …"));
        bindingFilter.setLeft(Icons.of(Feather.SEARCH));
        Button clear = new Button(null, Icons.of(Feather.X));
        clear.setId("clearBindingFilter");
        clear.getStyleClass().addAll(Styles.BUTTON_ICON, Styles.FLAT, Styles.SMALL);
        clear.setTooltip(new Tooltip(tr("Filter leeren (Esc)")));
        clear.setFocusTraversable(false);
        clear.setOnAction(e -> bindingFilter.clear());
        clear.visibleProperty().bind(filterActive);
        bindingFilter.setRight(clear);
        bindingFilter.setTooltip(new Tooltip(tr("Strg+F")));
        bindingFilterCount.setId("bindingFilterCount");
        bindingFilterCount.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
        bindingFilterCount.setMinWidth(Region.USE_PREF_SIZE);
        bindingFilter.textProperty().addListener((o, a, v) -> applyBindingFilter());
        bindingFilter.addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == javafx.scene.input.KeyCode.ESCAPE && !bindingFilter.getText().isEmpty()) {
                bindingFilter.clear();
                e.consume();
            } else if (e.getCode() == javafx.scene.input.KeyCode.DOWN
                    || e.getCode() == javafx.scene.input.KeyCode.ENTER) {
                // zur Tabelle springen, erster Treffer gewählt
                if (!visibleBindings.isEmpty() && bindingTable.getSelectionModel().getSelectedItem() == null) {
                    bindingTable.getSelectionModel().select(0);
                }
                bindingTable.requestFocus();
                e.consume();
            }
        });
        return bindingFilter;
    }

    /** Wendet den Text im Suchfeld auf die Tabelle an und behält die Auswahl, solange sie sichtbar bleibt. */
    private void applyBindingFilter() {
        filterActive.set(!bindingFilter.getText().isBlank());
        Binding selected = bindingTable.getSelectionModel().getSelectedItem();
        visibleBindings.setPredicate(bindingPredicate());
        if (selected != null && visibleBindings.contains(selected)) {
            bindingTable.getSelectionModel().select(selected);
            bindingTable.scrollTo(selected);
        } else if (!visibleBindings.isEmpty()) {
            // bisherige Auswahl ausgeblendet: ersten Treffer zeigen
            bindingTable.getSelectionModel().clearAndSelect(0);
            bindingTable.scrollTo(0);
        }
        bindingTable.setPlaceholder(filterActive.get()
                ? Ui.emptyHint(Feather.SEARCH, tr("Kein Binding passt zum Filter."))
                : bindingPlaceholder);
        updateFilterCount();
    }

    private void updateFilterCount() {
        bindingFilterCount.setText(model == null || !filterActive.get() ? ""
                : tr("%d von %d", visibleBindings.size(), model.bindings.size()));
    }

    /** Alle Wörter des Suchfelds müssen vorkommen (Groß-/Kleinschreibung egal); leer = alles. */
    private java.util.function.Predicate<Binding> bindingPredicate() {
        String text = bindingFilter.getText() == null ? "" : bindingFilter.getText().strip();
        if (text.isEmpty()) {
            return null;
        }
        List<String> words = List.of(text.toLowerCase(java.util.Locale.ROOT).split("\\s+"));
        return b -> {
            String haystack = searchText(b);
            return words.stream().allMatch(haystack::contains);
        };
    }

    /** Text, in dem der Filter sucht: Shape, Typ, Datenquelle, Abfrage(-Datei) und Folien. */
    private String searchText(Binding b) {
        StringBuilder text = new StringBuilder();
        for (String part : new String[] {b.shape, b.type == null ? null : typeLabel(b.type),
                b.type == null ? null : b.type.name(), b.manual && b.type != null ? tr("%s (manuell)", typeLabel(b.type))
                : null, b.source, b.queryFile,
                b.query, b.libraryQuery}) {
            if (part != null) {
                text.append(part).append('\n');
            }
        }
        for (int slide : slidesOf(b)) {
            text.append(tr("Folie")).append(' ').append(slide).append('\n');
        }
        return text.toString().toLowerCase(java.util.Locale.ROOT);
    }

    /** Folien der Vorlage, auf denen das Shape des Bindings liegt (leer, wenn nicht gefunden). */
    private List<Integer> slidesOf(Binding b) {
        return shapes.stream().filter(s -> s.name().equals(b.shape)).findFirst()
                .map(ShapeInfo::slides).orElse(List.of());
    }

    /** Strg+F: zum Reiter Bindings wechseln und das Suchfeld fokussieren. */
    @Override
    public boolean find() {
        if (model == null) {
            return false;
        }
        tabs.getSelectionModel().select(1);
        bindingFilter.requestFocus();
        bindingFilter.selectAll();
        return true;
    }

    /** Format für die Position eines gezogenen Bindings. */
    private static final javafx.scene.input.DataFormat BINDING_INDEX =
            new javafx.scene.input.DataFormat("application/x-pptupdater-binding");

    /** Zeile der Binding-Tabelle, die sich zum Umsortieren ziehen lässt. */
    private javafx.scene.control.TableRow<Binding> draggableRow() {
        var row = new javafx.scene.control.TableRow<Binding>();
        row.setOnDragDetected(e -> {
            if (row.isEmpty() || filterActive.get()) {
                return;
            }
            var board = row.startDragAndDrop(javafx.scene.input.TransferMode.MOVE);
            board.setDragView(row.snapshot(null, null));
            board.setContent(java.util.Map.of(BINDING_INDEX, row.getIndex()));
            e.consume();
        });
        row.setOnDragOver(e -> {
            if (e.getDragboard().hasContent(BINDING_INDEX)) {
                e.acceptTransferModes(javafx.scene.input.TransferMode.MOVE);
                e.consume();
            }
        });
        row.setOnDragDropped(e -> {
            Object from = e.getDragboard().getContent(BINDING_INDEX);
            boolean done = from instanceof Integer i && moveBinding(i,
                    row.isEmpty() ? model.bindings.size() - 1 : row.getIndex());
            e.setDropCompleted(done);
            e.consume();
        });
        return row;
    }

    /** Verschiebt ein Binding an eine andere Position (Ziehen in der Tabelle). */
    boolean moveBinding(int from, int to) {
        if (model == null || from < 0 || from >= model.bindings.size() || to < 0 || to >= model.bindings.size()
                || from == to) {
            return false;
        }
        commitUndoStep();
        Binding b = model.bindings.remove(from);
        model.bindings.add(to, b);
        bindingTable.getSelectionModel().select(b);
        structuralChanged();
        return true;
    }

    private void removeBinding() {
        Binding b = bindingTable.getSelectionModel().getSelectedItem();
        if (b == null || model == null) {
            return;
        }
        commitUndoStep();
        model.bindings.remove(b);
        structuralChanged();
        shapeTable.refresh();
        refreshBoxes();
    }

    private void addBinding(ShapeInfo info) {
        bindingFilter.clear();
        Binding b = new Binding();
        b.shape = info != null ? info.name() : "";
        b.type = info != null && info.suggestedType() != null ? info.suggestedType() : BindingType.TEXT;
        commitUndoStep();
        model.bindings.add(b);
        structuralChanged();
        tabs.getSelectionModel().select(1);
        bindingTable.getSelectionModel().select(b);
        bindingTable.scrollTo(b);
        shapeTable.refresh();
        refreshBoxes();
    }

    private void move(int delta) {
        Binding selected = bindingTable.getSelectionModel().getSelectedItem();
        int i = selected == null || filterActive.get() ? -1 : model.bindings.indexOf(selected);
        int j = i + delta;
        if (i < 0 || j < 0 || j >= model.bindings.size()) {
            return;
        }
        commitUndoStep();
        Binding b = model.bindings.remove(i);
        model.bindings.add(j, b);
        bindingTable.getSelectionModel().select(b);
        structuralChanged();
    }

    private String shapeState(Binding b) {
        if (shapesError != null) {
            return tr("Vorlage nicht lesbar");
        }
        return shapes.stream().filter(s -> s.name().equals(b.shape)).findFirst()
                .map(s -> StatusLabels.kind(s.kind()))
                .orElse(tr("nicht gefunden"));
    }

    private void buildBindingEditor() {
        shape.setId("binding-shape");
        shape.setEditable(true);
        shape.setMaxWidth(Double.MAX_VALUE);
        type.setId("binding-type");
        type.setConverter(converter(PresentationsView::typeLabel));
        manual.setId("binding-manual");
        source.setId("binding-source");
        source.setMaxWidth(Double.MAX_VALUE);
        bindingQuery = new QuerySourceEditor("binding-query", 12, "binding", queryHost,
                () -> PresentationModel.blank(source.getValue()), () -> PresentationModel.blank(shape.getValue()));
        bindingQuery.setPromptText("SELECT … FROM … WHERE fund_id = :fundId");
        bindingQuery.setOnChange(() -> {
            edit(b -> {
                b.query = bindingQuery.query();
                b.queryFile = bindingQuery.queryFile();
                b.libraryQuery = bindingQuery.libraryQuery();
                b.arguments = bindingQuery.arguments();
            });
            offerLibraryColumns(bindingTable.getSelectionModel().getSelectedItem());
        });
        headerRows.setId("binding-headerRows");
        headerRows.setEditable(true);
        headerRows.setPrefWidth(100);
        category.setId("binding-category");
        category.setPromptText(tr("z. B. nav_date oder nav_date:MMM yy"));
        rules.setId("binding-rules");
        rules.setPrefRowCount(2);
        rules.setPromptText(tr("optional, eine Regel je Zeile, z. B.\nvalue_month < 0: color=C00000\n"
                + "risk_class = 'Hoch': fill=FFC7CE, bold"));
        seriesColumn.setId("binding-seriesColumn");
        seriesColumn.setPromptText(tr("lange Form: Spalte mit dem Reihennamen, z. B. fund_id"));
        valueColumn.setId("binding-valueColumn");
        valueColumn.setPromptText(tr("lange Form: Spalte mit dem Wert, z. B. nav"));

        shape.valueProperty().addListener((o, a, v) -> edit(b -> b.shape = v));
        shape.getEditor().textProperty().addListener((o, a, v) -> edit(b -> b.shape = v));
        type.valueProperty().addListener((o, a, v) -> {
            edit(b -> b.type = v);
            updateTypeFields();
        });
        manual.selectedProperty().addListener((o, a, v) -> {
            edit(b -> b.manual = v);
            updateTypeFields();
        });
        source.valueProperty().addListener((o, a, v) -> edit(b -> b.source = v == null || v.isEmpty() ? null : v));
        headerRows.valueProperty().addListener((o, a, v) -> edit(b -> b.headerRows = v == null || v == 1 ? null : v));
        textRows.setId("binding-textRows");
        textRows.setConverter(converter(r -> r == com.pptupdater.core.config.TextRows.PARAGRAPHS
                ? tr("je Zeile ein Absatz (Aufzählung)") : tr("nur die erste Zeile")));
        textRows.valueProperty().addListener((o, a, v) -> edit(b -> b.rows = v));
        textLinks.setId("binding-links");
        textLinks.setPrefRowCount(2);
        textLinks.setPromptText(tr("optional, „Platzhalter = Spalte mit Adresse“ je Zeile, z. B.\n"
                + "fund_name = factsheet_url"));
        textLinks.textProperty().addListener((o, a, v) -> edit(b -> b.links = new ArrayList<>(
                PresentationModel.lines(v))));
        shapeLink.setId("binding-link");
        shapeLink.setPromptText(tr("optional: Spalte mit Adresse für einen Klick auf die Form"));
        shapeLink.textProperty().addListener((o, a, v) -> edit(b -> b.link = v));
        sizeColumn.setId("binding-sizeColumn");
        sizeColumn.setPromptText(tr("optional: Spalte mit dem Wert, z. B. quote"));
        sizeColumn.textProperty().addListener((o, a, v) -> edit(b -> b.sizeColumn = v));
        sizeMax.setId("binding-sizeMax");
        sizeMax.setPromptText(tr("Wert für volle Größe, Standard 1"));
        sizeMax.textProperty().addListener((o, a, v) -> edit(b -> {
            try {
                b.sizeMax = PresentationModel.blank(v) == null ? null : Double.valueOf(v.strip().replace(',', '.'));
            } catch (NumberFormatException e) {
                b.sizeMax = null;
            }
        }));
        sizeDirection.setId("binding-sizeDirection");
        sizeDirection.setConverter(converter(d -> d == com.pptupdater.core.config.SizeConfig.Direction.HEIGHT
                ? tr("Höhe (unten bleibt)") : tr("Breite (links bleibt)")));
        sizeDirection.valueProperty().addListener((o, a, v) -> edit(b -> b.sizeDirection = v));
        altText.setId("binding-altText");
        altText.setPromptText(tr("optional: Alternativtext für Screenreader, mit Platzhaltern"));
        altText.textProperty().addListener((o, a, v) -> edit(b -> b.altText = v));
        dynamicColumns.setId("binding-dynamicColumns");
        dynamicColumns.setText(tr("Spalten nach dem Ergebnis anlegen (Kopf aus Spaltennamen)"));
        dynamicColumns.selectedProperty().addListener((o, a, v) -> edit(b -> b.dynamicColumns = v));
        mergeColumns.setId("binding-mergeColumns");
        mergeColumns.setPrefRowCount(2);
        mergeColumns.setPromptText(tr("optional, eine Spalte je Zeile: gleiche Werte untereinander verbinden"));
        mergeColumns.textProperty().addListener((o, a, v) -> edit(b -> b.mergeColumns = new ArrayList<>(
                PresentationModel.lines(v))));
        footerRows.setId("binding-footerRows");
        footerRows.setEditable(true);
        footerRows.setPrefWidth(100);
        footerRows.valueProperty().addListener((o, a, v) -> edit(b -> b.footerRows = v == null || v == 0 ? null : v));
        rowsPerSlide.setId("binding-rowsPerSlide");
        rowsPerSlide.setEditable(true);
        rowsPerSlide.setPrefWidth(100);
        rowsPerSlide.setTooltip(new Tooltip(tr("Höchstens so viele Zeilen je Folie; weitere Zeilen kommen auf Kopien "
                + "der Folie direkt dahinter. Platzhalter {seite} und {seiten} z. B. im Titel. 0 = alle Zeilen auf "
                + "einer Folie.")));
        rowsPerSlide.valueProperty().addListener((o, a, v) -> edit(b -> b.rowsPerSlide = v == null || v == 0 ? null
                : v));
        bubbleSize.setId("binding-bubbleSize");
        bubbleSize.setPromptText(tr("nur Blasendiagramme: Spalte mit der Blasengröße"));
        bubbleSize.textProperty().addListener((o, a, v) -> edit(b -> b.bubbleSize = v));
        categoryGroup.setId("binding-categoryGroup");
        categoryGroup.setPromptText(tr("optional: äußere Ebene, z. B. jahr über monat (Vorlage mit zwei Kategorienspalten)"));
        categoryGroup.textProperty().addListener((o, a, v) -> edit(b -> b.categoryGroup = v));
        axisScale.setId("binding-axisScale");
        axisScale.getItems().addAll(com.pptupdater.core.config.AxisScale.values());
        axisScale.setConverter(converter(PresentationsView::axisScaleLabel));
        axisScale.valueProperty().addListener((o, a, v) -> {
            edit(b -> b.axisScale = v);
            updateAxisFields();
        });
        axisPadding.setId("binding-axisPadding");
        axisPadding.setPromptText(tr("Rand in Prozent, Standard 10"));
        axisPadding.setPrefWidth(150);
        axisPadding.textProperty().addListener((o, a, v) -> edit(b -> b.axisPadding = percent(v)));
        axisPaddingOf.setId("binding-axisPaddingOf");
        axisPaddingOf.getItems().addAll(com.pptupdater.core.config.AxisPadding.values());
        axisPaddingOf.setConverter(converter(p -> p == com.pptupdater.core.config.AxisPadding.VALUE
                ? tr("bezogen auf den Wert") : tr("bezogen auf die Spannweite")));
        axisPaddingOf.valueProperty().addListener((o, a, v) -> edit(b -> b.axisPaddingOf = v));
        axisIncludeZero.setId("binding-axisIncludeZero");
        axisIncludeZero.setText(tr("0 einschließen"));
        axisIncludeZero.setTooltip(new Tooltip(tr("Die Achse reicht immer bis 0, z. B. für Säulen und Balken")));
        axisIncludeZero.selectedProperty().addListener((o, a, v) -> edit(b -> b.axisIncludeZero = v));
        axisHint.setId("binding-axisHint");
        axisHint.setWrapText(true);
        axisHint.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
        axisMin.setId("binding-axisMin");
        axisMin.setPromptText(tr("Minimum"));
        axisMin.setPrefWidth(90);
        axisMin.textProperty().addListener((o, a, v) -> edit(b -> b.axisMin = number(v)));
        axisMax.setId("binding-axisMax");
        axisMax.setPromptText(tr("Maximum"));
        axisMax.setPrefWidth(90);
        axisMax.textProperty().addListener((o, a, v) -> edit(b -> b.axisMax = number(v)));
        axisMajorUnit.setId("binding-axisMajorUnit");
        axisMajorUnit.setPromptText(tr("Intervall"));
        axisMajorUnit.setPrefWidth(90);
        axisMajorUnit.textProperty().addListener((o, a, v) -> edit(b -> b.axisMajorUnit = number(v)));
        axisFormat.setId("binding-axisFormat");
        axisFormat.setPromptText(tr("Format, z. B. 0 %"));
        axisFormat.setPrefWidth(120);
        axisFormat.textProperty().addListener((o, a, v) -> edit(b -> b.axisFormat = v));
        dataLabels.setId("binding-dataLabels");
        dataLabels.getItems().add(null);
        dataLabels.getItems().addAll(com.pptupdater.core.config.DataLabels.values());
        dataLabels.setConverter(converter(d -> d == null ? tr("wie in der Vorlage") : switch (d) {
            case VALUE -> tr("Wert");
            case PERCENT -> tr("Prozent");
            case CATEGORY -> tr("Kategorie und Wert");
            case NONE -> tr("keine");
        }));
        dataLabels.valueProperty().addListener((o, a, v) -> edit(b -> b.dataLabels = v));
        numberFormat.setId("binding-numberFormat");
        numberFormat.setPromptText(tr("optional: Excel-Format der Werte, z. B. #,##0.0 oder 0.0 %"));
        numberFormat.textProperty().addListener((o, a, v) -> edit(b -> b.numberFormat = v));
        category.textProperty().addListener((o, a, v) -> edit(b -> b.category = v));
        rules.textProperty().addListener((o, a, v) -> edit(b -> b.rules = new ArrayList<>(PresentationModel.lines(v))));
        seriesColors.setId("binding-seriesColors");
        seriesColors.setPrefRowCount(2);
        seriesColors.setPromptText(tr("optional, „Reihenname = Farbe“ je Zeile, z. B.\nBenchmark = ci-grau"));
        categoryColors.setId("binding-categoryColors");
        categoryColors.setPrefRowCount(2);
        categoryColors.setPromptText(tr("optional, „Kategorie = Farbe“ je Zeile (Charts mit einer Reihe), z. B.\n"
                + "Aktien = ci-blau"));
        colorNames.setId("colorNames");
        colorNames.setWrapText(true);
        colorNames.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
        seriesColors.textProperty().addListener((o, a, v) -> edit(b -> b.seriesColors =
                new ArrayList<>(PresentationModel.lines(v))));
        categoryColors.textProperty().addListener((o, a, v) -> edit(b -> b.categoryColors =
                new ArrayList<>(PresentationModel.lines(v))));
        seriesColumn.textProperty().addListener((o, a, v) -> edit(b -> b.seriesColumn = v));
        valueColumn.textProperty().addListener((o, a, v) -> edit(b -> b.valueColumn = v));

        slideMode.setId("binding-slideMode");
        slideMode.setConverter(converter(PresentationsView::slideModeLabel));
        slideMode.valueProperty().addListener((o, a, v) -> {
            edit(b -> b.mode = v);
            slideModeHint.setText(slideModeHint(v));
        });
        slideModeHint.setId("slideModeHint");
        slideModeHint.setWrapText(true);
        slideModeHint.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
        textTarget.setId("binding-textTarget");
        textTarget.setConverter(converter(t -> t == com.pptupdater.core.config.TextTarget.NOTES
                ? tr("Sprechernotizen der Folie") : tr("Shape (Text, Tabelle, Chart-Titel)")));
        textTarget.valueProperty().addListener((o, a, v) -> edit(b -> b.target = v));

        GridPane grid = form();
        int row = 0;
        grid.addRow(row++, new Label(tr("Shape")), shape);
        grid.addRow(row++, new Label(tr("Typ")), new HBox(16, type, manual));
        grid.addRow(row++, new Label(tr("Datenquelle")), source);
        Label queryLabel = new Label(tr("Abfrage (SQL)"));
        GridPane.setValignment(queryLabel, javafx.geometry.VPos.TOP);
        queryLabel.setPadding(new Insets(4, 0, 0, 0));
        grid.addRow(row++, queryLabel, bindingQuery);
        grid.add(buildTableBrowser(), 1, row++);
        grid.addRow(row, new Label(tr("Alternativtext")), altText);

        slideFields.getColumnConstraints().setAll(grid.getColumnConstraints());
        slideFields.setHgap(12);
        slideFields.setVgap(10);
        slideFields.addRow(0, new Label(tr("Folie")), slideMode);
        slideFields.add(slideModeHint, 1, 1);
        textFields.getColumnConstraints().setAll(grid.getColumnConstraints());
        textFields.setHgap(12);
        textFields.setVgap(10);
        textFields.addRow(0, new Label(tr("Ersetzen in")), textTarget);
        textFields.addRow(1, new Label(tr("Mehrere Zeilen")), textRows);
        textFields.addRow(2, new Label(tr("Links")), textLinks);
        shapeFields.getColumnConstraints().setAll(grid.getColumnConstraints());
        shapeFields.setHgap(12);
        shapeFields.setVgap(10);
        shapeFields.addRow(0, new Label(tr("Größe nach Spalte")), sizeColumn);
        shapeFields.addRow(1, new Label(tr("Wert für volle Größe")), new HBox(12, sizeMax, sizeDirection));
        shapeFields.addRow(2, new Label(tr("Link-Spalte")), shapeLink);
        rulesFields.getColumnConstraints().setAll(grid.getColumnConstraints());
        rulesFields.setHgap(12);
        rulesFields.setVgap(10);
        rulesFields.addRow(0, new Label(tr("Formatregeln")), rules);
        tableFields.getColumnConstraints().setAll(grid.getColumnConstraints());
        tableFields.setHgap(12);
        tableFields.setVgap(10);
        tableFields.addRow(0, new Label(tr("Spalten")), columns);
        tableFields.addRow(1, new Label(tr("Kopfzeilen der Vorlage")), headerRows);
        tableFields.addRow(2, new Label(tr("Fußzeilen der Vorlage")), footerRows);
        tableFields.add(dynamicColumns, 1, 3);
        tableFields.addRow(4, new Label(tr("Zellen verbinden")), mergeColumns);
        tableFields.addRow(5, new Label(tr("Zeilen je Folie")), rowsPerSlide);
        chartFields.getColumnConstraints().setAll(grid.getColumnConstraints());
        chartFields.setHgap(12);
        chartFields.setVgap(10);
        chartFields.addRow(0, new Label(tr("Kategorie-Spalte")), withColumnMenu(category, "columnMenu-category",
                category::setText));
        chartFields.addRow(1, new Label(tr("Reihen-Spalten")), series);
        Label longHint = new Label(tr("Oder lange Form (eine Zeile je Kategorie und Reihe, Reihen aus den Daten):"));
        longHint.setWrapText(true);
        longHint.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
        chartFields.add(longHint, 1, 2);
        chartFields.addRow(3, new Label(tr("Reihenname-Spalte")), withColumnMenu(seriesColumn,
                "columnMenu-seriesColumn", seriesColumn::setText));
        chartFields.addRow(4, new Label(tr("Wert-Spalte")), withColumnMenu(valueColumn, "columnMenu-valueColumn",
                valueColumn::setText));
        chartFields.addRow(5, new Label(tr("Reihenfarben")), seriesColors);
        chartFields.addRow(6, new Label(tr("Kategoriefarben")), categoryColors);
        chartFields.add(colorNames, 1, 7);
        chartFields.addRow(8, new Label(tr("Äußere Kategorie")), withColumnMenu(categoryGroup,
                "columnMenu-categoryGroup", categoryGroup::setText));
        chartFields.addRow(9, new Label(tr("Blasengröße-Spalte")), withColumnMenu(bubbleSize,
                "columnMenu-bubbleSize", bubbleSize::setText));
        HBox axisRow = new HBox(8, axisScale, axisFormat);
        axisRow.setAlignment(Pos.CENTER_LEFT);
        chartFields.addRow(10, new Label(tr("Werteachse")), axisRow);
        axisLimitsLabel.setText(tr("Grenzen"));
        axisLimits.getChildren().setAll(axisMin, axisMax, axisMajorUnit);
        chartFields.addRow(11, axisLimitsLabel, axisLimits);
        axisPaddingLabel.setText(tr("Rand"));
        axisPaddingRow.getChildren().setAll(axisPadding, axisPaddingOf, axisIncludeZero);
        axisPaddingRow.setAlignment(Pos.CENTER_LEFT);
        chartFields.addRow(12, axisPaddingLabel, axisPaddingRow);
        chartFields.add(axisHint, 1, 13);
        chartFields.addRow(14, new Label(tr("Datenbeschriftungen")), dataLabels);
        chartFields.addRow(15, new Label(tr("Zahlenformat")), numberFormat);

        Button test = new Button(tr("Abfrage testen"), Icons.of(Feather.PLAY_CIRCLE));
        test.setId("testQuery");
        test.setOnAction(e -> testQuery());
        previewInfo.setId("previewInfo");
        previewInfo.setWrapText(true);
        preview.setId("queryPreview");
        preview.setPrefHeight(200);
        preview.getStyleClass().addAll(Styles.DENSE, Styles.STRIPED);
        preview.setPlaceholder(new Label(tr("Noch keine Vorschau.")));
        testValues.setAlignment(Pos.CENTER_LEFT);
        Label testTitle = new Label(tr("Abfrage testen"));
        testTitle.getStyleClass().add(Styles.TITLE_4);
        HBox testRow = new HBox(12, test, previewInfo);
        testRow.setAlignment(Pos.CENTER_LEFT);
        VBox testBox = new VBox(8, testTitle, testValues, testRow, preview);

        Label editorTitle = new Label(tr("Binding bearbeiten"));
        editorTitle.getStyleClass().add(Styles.TITLE_4);
        bindingEditor.getChildren().setAll(editorTitle, grid, textFields, slideFields, shapeFields, tableFields,
                rulesFields, chartFields, testBox);
    }

    /**
     * Feld mit Menü „Spalte“: bietet die Spalten der letzten Testabfrage an. Vor einem Test ist das Menü
     * leer und weist darauf hin.
     */
    private HBox withColumnMenu(javafx.scene.control.Control field, String id,
                                java.util.function.Consumer<String> insert) {
        javafx.scene.control.MenuButton menu = new javafx.scene.control.MenuButton(tr("Spalte"));
        menu.setId(id);
        menu.setMinWidth(Region.USE_PREF_SIZE);
        menu.setTooltip(new Tooltip(tr("Spalte aus dem Ergebnis von „Abfrage testen“ übernehmen")));
        menu.setOnShowing(e -> {
            menu.getItems().clear();
            if (testedColumns.isEmpty()) {
                MenuItem hint = new MenuItem(tr("Zuerst „Abfrage testen“"));
                hint.setDisable(true);
                menu.getItems().add(hint);
            }
            for (String c : testedColumns) {
                MenuItem item = new MenuItem(c.toLowerCase(java.util.Locale.ROOT));
                item.setOnAction(a -> insert.accept(item.getText()));
                menu.getItems().add(item);
            }
        });
        HBox box = new HBox(8, field, menu);
        HBox.setHgrow(field, Priority.ALWAYS);
        box.setAlignment(Pos.TOP_LEFT);
        return box;
    }

    /** Aufklappbare Liste der Tabellen und Spalten der gewählten Datenquelle; Doppelklick fügt den Namen ein. */
    private Node buildTableBrowser() {
        tableBrowser.setId("tableBrowser");
        tableBrowser.setText(tr("Tabellen und Spalten der Datenquelle"));
        tableBrowser.setExpanded(false);
        tableBrowser.setAnimated(false);
        tables = new TableBrowser("table", bindingQuery::insert);
        tableBrowser.setContent(tables);
        tableBrowser.expandedProperty().addListener((o, a, open) -> {
            if (open) {
                loadTables();
            }
        });
        source.valueProperty().addListener((o, a, v) -> {
            if (tableBrowser.isExpanded()) {
                loadTables();
            }
        });
        return tableBrowser;
    }

    private void loadTables() {
        String id = PresentationModel.blank(source.getValue());
        if (id != null) {
            schema.request(id, () -> {
                if (id.equals(PresentationModel.blank(source.getValue()))) {
                    tables.show(id, schema.state(id));
                }
            });
        }
        tables.show(id, schema.state(id));
    }

    /** Laden der Tabellen vorbereiten: Datenquelle aus dem (auch ungespeicherten) Stand der Datenquellen. */
    private java.util.concurrent.Callable<List<TableInfo>> prepareTables(String id) {
        DataSourcesConfig sourcesForTables;
        try {
            sourcesForTables = testDataSources();
        } catch (ConfigException e) {
            throw new IllegalStateException(tr("Datenquellen fehlerhaft: %s", String.join("; ", e.problems())), e);
        }
        var ds = sourcesForTables.find(id)
                .orElseThrow(() -> new IllegalStateException(tr("Datenquelle '%s' ist nicht definiert", id)));
        Path root = workspace.root();
        return () -> {
            try (DataSourceConnector connector = Connectors.create(ds.resolvedAgainst(root), passwords)) {
                return connector.tables(500);
            }
        };
    }

    /** Für Komponenten, die vor dem Konstruktor angelegt werden. */
    private Dialogs dialogs() {
        return dialogs;
    }

    private static GridPane form() {
        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(10);
        grid.getColumnConstraints().addAll(new ColumnConstraints(170), new ColumnConstraints(200, 460, 760));
        return grid;
    }

    private void edit(java.util.function.Consumer<Binding> change) {
        Binding b = bindingTable.getSelectionModel().getSelectedItem();
        if (updating || b == null) {
            return;
        }
        change.accept(b);
        changed();
        bindingTable.refresh();
        shapeTable.refresh();
        refreshBoxes();
    }

    private void showBinding(Binding b) {
        bindingEditor.setVisible(b != null);
        bindingEditor.setManaged(b != null);
        preview.getColumns().clear();
        preview.getItems().clear();
        previewInfo.setText("");
        if (b == null) {
            return;
        }
        updating = true;
        shape.setValue(b.shape);
        shape.getEditor().setText(b.shape);
        type.setValue(b.type);
        manual.setSelected(b.manual);
        source.setValue(b.source == null ? "" : b.source);
        bindingQuery.load(b.query, b.queryFile, b.libraryQuery, b.arguments);
        columns.setValue(b.columns);
        headerRows.getValueFactory().setValue(b.headerRows == null ? Integer.valueOf(1) : b.headerRows);
        category.setText(b.category == null ? "" : b.category);
        series.setValue(b.series);
        rules.setText(String.join("\n", b.rules));
        seriesColors.setText(String.join("\n", b.seriesColors));
        categoryColors.setText(String.join("\n", b.categoryColors));
        seriesColumn.setText(b.seriesColumn == null ? "" : b.seriesColumn);
        valueColumn.setText(b.valueColumn == null ? "" : b.valueColumn);
        slideMode.setValue(b.mode == null ? com.pptupdater.core.config.SlideMode.REMOVE : b.mode);
        slideModeHint.setText(slideModeHint(slideMode.getValue()));
        textTarget.setValue(b.target == null ? com.pptupdater.core.config.TextTarget.SHAPE : b.target);
        textRows.setValue(b.rows == null ? com.pptupdater.core.config.TextRows.FIRST : b.rows);
        textLinks.setText(String.join("\n", b.links));
        shapeLink.setText(b.link == null ? "" : b.link);
        sizeColumn.setText(b.sizeColumn == null ? "" : b.sizeColumn);
        sizeMax.setText(b.sizeMax == null ? "" : PresentationModel.number(b.sizeMax));
        sizeDirection.setValue(b.sizeDirection == null ? com.pptupdater.core.config.SizeConfig.Direction.WIDTH
                : b.sizeDirection);
        altText.setText(b.altText == null ? "" : b.altText);
        dynamicColumns.setSelected(b.dynamicColumns);
        mergeColumns.setText(String.join("\n", b.mergeColumns));
        footerRows.getValueFactory().setValue(b.footerRows == null ? Integer.valueOf(0) : b.footerRows);
        rowsPerSlide.getValueFactory().setValue(b.rowsPerSlide == null ? Integer.valueOf(0) : b.rowsPerSlide);
        bubbleSize.setText(b.bubbleSize == null ? "" : b.bubbleSize);
        categoryGroup.setText(b.categoryGroup == null ? "" : b.categoryGroup);
        axisScale.setValue(b.axisScale == null ? com.pptupdater.core.config.AxisScale.TEMPLATE : b.axisScale);
        axisPadding.setText(b.axisPadding == null ? ""
                : java.math.BigDecimal.valueOf(b.axisPadding).movePointRight(2).stripTrailingZeros().toPlainString());
        axisPaddingOf.setValue(b.axisPaddingOf == null ? com.pptupdater.core.config.AxisPadding.RANGE
                : b.axisPaddingOf);
        axisIncludeZero.setSelected(b.axisIncludeZero);
        axisMin.setText(b.axisMin == null ? "" : PresentationModel.number(b.axisMin));
        axisMax.setText(b.axisMax == null ? "" : PresentationModel.number(b.axisMax));
        axisMajorUnit.setText(b.axisMajorUnit == null ? "" : PresentationModel.number(b.axisMajorUnit));
        axisFormat.setText(b.axisFormat == null ? "" : b.axisFormat);
        dataLabels.setValue(b.dataLabels);
        numberFormat.setText(b.numberFormat == null ? "" : b.numberFormat);
        updating = false;
        updateTypeFields();
        offerLibraryColumns(b);
    }

    /**
     * Beschreibt die Bibliotheks-Abfrage des Bindings ihre Ergebnisspalten ({@code @column}), stehen diese gleich
     * als Spalten zur Auswahl – ohne „Abfrage testen“. Ein späterer Test ersetzt sie durch das echte Ergebnis.
     */
    private void offerLibraryColumns(Binding b) {
        var lookup = b == null || PresentationModel.blank(b.libraryQuery) == null ? null
                : library().find(b.libraryQuery.strip());
        List<String> names = lookup == null || !lookup.found() ? List.of() : lookup.query().columns().stream()
                .map(com.pptupdater.core.library.LibraryColumn::name).toList();
        if (names.isEmpty() && !columnsFromLibrary || names.equals(testedColumns)) {
            // keine Beschreibung: Vorschläge aus einem Test bleiben, die einer anderen Bibliotheks-Abfrage nicht
            return;
        }
        columnsFromLibrary = !names.isEmpty();
        testedColumns = names;
        ValueFormatter sample = new ValueFormatter(model == null || PresentationModel.blank(model.locale) == null
                ? ValueFormatter.LOCALE : java.util.Locale.forLanguageTag(model.locale.strip()));
        columns.setResult(names, List.of(), sample);
        series.setResult(names, List.of(), sample);
    }

    private void updateTypeFields() {
        BindingType t = type.getValue();
        boolean table = t == BindingType.TABLE;
        boolean chart = t == BindingType.CHART;
        tableFields.setVisible(table);
        tableFields.setManaged(table);
        slideFields.setVisible(t == BindingType.SLIDE);
        slideFields.setManaged(t == BindingType.SLIDE);
        textFields.setVisible(t == BindingType.TEXT);
        textFields.setManaged(t == BindingType.TEXT);
        shapeFields.setVisible(t == BindingType.SHAPE);
        shapeFields.setManaged(t == BindingType.SHAPE);
        boolean withRules = table || t == BindingType.TEXT || t == BindingType.SHAPE;
        rulesFields.setVisible(withRules);
        rulesFields.setManaged(withRules);
        chartFields.setVisible(chart);
        chartFields.setManaged(chart);
        updateAxisFields();
        boolean active = !manual.isSelected();
        source.setDisable(!active);
        bindingQuery.setDisable(!active);
    }

    /** Felder der Werteachse passend zur gewählten Skalierung ein- und ausblenden. */
    private void updateAxisFields() {
        var scale = axisScale.getValue() == null ? com.pptupdater.core.config.AxisScale.TEMPLATE
                : axisScale.getValue();
        boolean limits = scale == com.pptupdater.core.config.AxisScale.FIXED
                || scale == com.pptupdater.core.config.AxisScale.DATA;
        boolean data = scale == com.pptupdater.core.config.AxisScale.DATA;
        for (javafx.scene.Node n : List.of(axisLimitsLabel, axisLimits)) {
            n.setVisible(limits);
            n.setManaged(limits);
        }
        for (javafx.scene.Node n : List.of(axisPaddingLabel, axisPaddingRow)) {
            n.setVisible(data);
            n.setManaged(data);
        }
        axisMin.setPromptText(data ? tr("Minimum (leer = aus Daten)") : tr("Minimum"));
        axisMax.setPromptText(data ? tr("Maximum (leer = aus Daten)") : tr("Maximum"));
        axisMin.setPrefWidth(data ? 170 : 90);
        axisMax.setPrefWidth(data ? 170 : 90);
        axisHint.setText(axisScaleHint(scale));
    }

    static String axisScaleLabel(com.pptupdater.core.config.AxisScale scale) {
        if (scale == null) {
            return "";
        }
        return switch (scale) {
            case TEMPLATE -> tr("Wie in der Vorlage");
            case FIXED -> tr("Fest");
            case AUTO -> tr("PowerPoint automatisch");
            case DATA -> tr("Aus den Daten");
        };
    }

    private static String axisScaleHint(com.pptupdater.core.config.AxisScale scale) {
        return switch (scale) {
            case TEMPLATE -> tr("Skalierung der Vorlage bleibt unverändert; das Format gilt trotzdem.");
            case FIXED -> tr("Feste Werte; leere Felder bleiben wie in der Vorlage.");
            case AUTO -> tr("Feste Grenzen der Vorlage werden entfernt, PowerPoint skaliert selbst.");
            case DATA -> tr("Kleinster und größter Wert mit Rand, auf runde Werte gerundet. Der Rand reicht nicht "
                    + "über 0 hinaus. Ein eingetragenes Minimum oder Maximum gilt statt des berechneten Werts.");
        };
    }

    private void refreshSources() {
        library = null;
        List<String> ids = new ArrayList<>();
        ids.add("");
        try {
            DataSourcesConfig all = testDataSources();
            all.datasources().forEach(ds -> ids.add(ds.id()));
            var effective = all.colors().merge(model == null ? null : model.colors);
            presentationColors.setInherited(all.colors());
            var names = effective.colors().keySet();
            colorNames.setText(names.isEmpty()
                    ? tr("Farben als RRGGBB oder als Name aus %s (neben datasources.json; noch keine Farben definiert).",
                            com.pptupdater.core.config.ColorConfig.FILE_NAME)
                    : tr("Farbnamen aus %s: %s. Ohne Eintrag: feste Farben je Reihe und Kategorie aus %s, neue Reihen "
                            + "in den Farben der Palette.", com.pptupdater.core.config.ColorConfig.FILE_NAME,
                            String.join(", ", names), com.pptupdater.core.config.ColorConfig.FILE_NAME));
        } catch (ConfigException e) {
            colorNames.setText(tr("%s fehlerhaft: %s", com.pptupdater.core.config.ColorConfig.FILE_NAME,
                    String.join("; ", e.problems())));
            // Datenquellen-Datei fehlerhaft: Auswahl bleibt leer, die Prüfung meldet es
        }
        String selected = source.getValue();
        String seriesSelected = seriesSource.getValue();
        updating = true;
        source.setItems(FXCollections.observableArrayList(ids));
        source.setValue(selected);
        seriesSource.setItems(FXCollections.observableArrayList(ids));
        seriesSource.setValue(seriesSelected);
        updating = false;
    }

    private void refreshShapeChoices() {
        String text = shape.getEditor().getText();
        updating = true;
        shape.setItems(FXCollections.observableArrayList(shapes.stream().map(ShapeInfo::name).toList()));
        shape.getEditor().setText(text);
        updating = false;
    }

    private void rebuildTestValues() {
        testValues.getChildren().clear();
        testInputs.clear();
        if (model == null) {
            return;
        }
        Label label = new Label(tr("Testwerte:"));
        label.getStyleClass().add(Styles.TEXT_MUTED);
        testValues.getChildren().add(label);
        sampleValues().forEach((n, v) -> {
            String text = v instanceof LocalDate d ? RunView.GERMAN_DATE.format(d)
                    : v.equals(n) ? "" : String.valueOf(v);
            TextField field = new TextField(text);
            field.setPromptText(n);
            field.setPrefWidth(130);
            field.setId("test-" + n);
            testInputs.put(n, field);
            testValues.getChildren().addAll(new Label(n), field);
        });
    }

    /** F12: Abfrage mit Testwerten ausführen und die ersten Zeilen zeigen. */
    private void testQuery() {
        Binding b = bindingTable.getSelectionModel().getSelectedItem();
        if (b == null) {
            return;
        }
        com.pptupdater.core.library.LibraryQuery libraryQuery = null;
        if (PresentationModel.blank(b.libraryQuery) != null) {
            var lookup = library().find(b.libraryQuery.strip());
            if (!lookup.found()) {
                showPreviewError(String.join("; ", lookup.problems()));
                return;
            }
            libraryQuery = lookup.query();
        }
        String sqlText = libraryQuery != null ? libraryQuery.sql()
                : PresentationModel.blank(b.queryFile) != null ? queryFiles.text(b.queryFile).orElse(null) : b.query;
        String effectiveSource = PresentationModel.blank(b.source) != null ? b.source.strip()
                : libraryQuery != null ? libraryQuery.source() : null;
        if (effectiveSource == null || PresentationModel.blank(sqlText) == null) {
            showPreviewError(PresentationModel.blank(b.queryFile) != null && libraryQuery == null
                    ? tr("Abfrage-Datei nicht gefunden: %s", b.queryFile.strip())
                    : tr("Datenquelle und Abfrage angeben."));
            return;
        }
        Map<String, Object> values = new LinkedHashMap<>();
        for (Parameter p : model.parameters) {
            TextField field = testInputs.get(p.name);
            String raw = field == null ? "" : field.getText();
            if (raw == null || raw.isBlank()) {
                continue;
            }
            try {
                values.put(p.name, p.type.parse(raw));
            } catch (IllegalArgumentException e) {
                showPreviewError(tr("Testwert für %s: %s", p.name, e.getMessage()));
                return;
            }
        }
        Map<String, Object> queryValues;
        if (libraryQuery == null) {
            queryValues = values;
        } else {
            try {
                queryValues = com.pptupdater.core.library.QueryArguments.resolve(libraryQuery, b.arguments, values,
                        LocalDate.now());
            } catch (IllegalArgumentException e) {
                showPreviewError(e.getMessage());
                return;
            }
        }
        DataSourcesConfig ds;
        try {
            ds = testDataSources();
            previewUsedUnsaved = unsavedDataSources.get().isPresent();
        } catch (ConfigException e) {
            showPreviewError(tr("Datenquellen fehlerhaft: %s", String.join("; ", e.problems())));
            return;
        }
        String sourceId = effectiveSource;
        String sql = sqlText;
        Task<QueryResult> task = new Task<>() {
            @Override
            protected QueryResult call() throws Exception {
                try (DataSources sources = new DataSources(ds, Connectors.factory(passwords))) {
                    // eine Zeile mehr, um „mehr als 50 Zeilen“ anzeigen zu können
                    return sources.preview(sourceId, sql, queryValues, PREVIEW_ROWS + 1);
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
        testedColumns = result.columns();
        columnsFromLibrary = false;
        ValueFormatter sample = new ValueFormatter(model == null || PresentationModel.blank(model.locale) == null
                ? ValueFormatter.LOCALE : java.util.Locale.forLanguageTag(model.locale.strip()));
        List<Object> first = result.isEmpty() ? List.of() : result.rows().getFirst();
        columns.setResult(result.columns(), first, sample);
        series.setResult(result.columns(), first, sample);
        preview.getColumns().clear();
        ValueFormatter formatter = new ValueFormatter();
        for (int i = 0; i < result.columns().size(); i++) {
            int index = i;
            TableColumn<List<Object>, String> col = new TableColumn<>(result.columns().get(i));
            col.setCellValueFactory(c -> new SimpleStringProperty(formatter.format(c.getValue().get(index))));
            col.setPrefWidth(130);
            preview.getColumns().add(col);
        }
        preview.setItems(FXCollections.observableArrayList(result.rows().stream()
                .limit(PREVIEW_ROWS).toList()));
        previewInfo.setText((result.rowCount() > PREVIEW_ROWS
                ? tr("Mehr als %d Zeilen (die ersten %d angezeigt)", PREVIEW_ROWS, PREVIEW_ROWS)
                : result.rowCount() == 1 ? tr("1 Zeile") : tr("%d Zeilen", result.rowCount()))
                + " · " + ms + " ms" + (previewUsedUnsaved ? " · " + tr("ungespeicherte Datenquellen") : "")
                + columnHints(result));
        previewInfo.getStyleClass().removeAll(Styles.DANGER, Styles.SUCCESS);
        previewInfo.getStyleClass().add(Styles.SUCCESS);
    }

    /** Hinweis auf Spalten aus dem Binding, die das Ergebnis nicht enthält. */
    private String columnHints(QueryResult result) {
        Binding b = bindingTable.getSelectionModel().getSelectedItem();
        if (b == null) {
            return "";
        }
        List<String> wanted = new ArrayList<>();
        if (b.type == BindingType.TABLE) {
            b.columns.forEach(c -> wanted.add(com.pptupdater.core.config.ColumnSpec.parse(c).column()));
        } else if (b.type == BindingType.CHART) {
            if (b.category != null && !b.category.isBlank()) {
                wanted.add(com.pptupdater.core.config.ColumnSpec.parse(b.category).column());
            }
            wanted.addAll(b.series);
            for (String c : java.util.Arrays.asList(b.seriesColumn, b.valueColumn)) {
                if (c != null && !c.isBlank()) {
                    wanted.add(c.strip());
                }
            }
        }
        List<String> missing = wanted.stream().filter(c -> result.columnIndex(c).isEmpty()).toList();
        return missing.isEmpty() ? "" : tr(" · Spalten fehlen im Ergebnis: %s", String.join(", ", missing));
    }

    private void showPreviewError(String message) {
        preview.getColumns().clear();
        preview.getItems().clear();
        previewInfo.setText(message);
        previewInfo.getStyleClass().removeAll(Styles.DANGER, Styles.SUCCESS);
        previewInfo.getStyleClass().add(Styles.DANGER);
    }

    // --- Reiter Shapes der Vorlage ------------------------------------------------------------

    private Node buildShapes() {
        shapeTable.setId("shapeTable");
        shapeTable.getStyleClass().addAll(Styles.STRIPED, Tweaks.EDGE_TO_EDGE);
        shapeTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        TableColumn<ShapeInfo, String> nameCol = new TableColumn<>(tr("Name"));
        nameCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().name()));
        nameCol.setMinWidth(180);
        TableColumn<ShapeInfo, String> kindCol = new TableColumn<>(tr("Art"));
        kindCol.setCellValueFactory(c -> new SimpleStringProperty(StatusLabels.kind(c.getValue().kind())));
        kindCol.setMinWidth(100);
        TableColumn<ShapeInfo, String> slidesCol = new TableColumn<>(tr("Folie"));
        slidesCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().slides().stream()
                .map(String::valueOf).collect(Collectors.joining(", "))));
        slidesCol.setMinWidth(80);
        TableColumn<ShapeInfo, String> boundCol = new TableColumn<>(tr("Binding"));
        boundCol.setCellValueFactory(c -> new SimpleStringProperty(bindingOf(c.getValue())));
        boundCol.setMinWidth(120);
        shapeTable.getColumns().setAll(List.of(nameCol, kindCol, slidesCol, boundCol));
        shapeTable.setPlaceholder(Ui.emptyHint(Feather.LAYERS, tr("Die Vorlage enthält keine benannten Shapes. In"
                + " PowerPoint im Auswahlbereich (Alt+F10) Namen vergeben.")));

        Button bind = new Button(tr("Binding anlegen"), Icons.of(Feather.LINK));
        bind.setId("bindShape");
        bind.disableProperty().bind(shapeTable.getSelectionModel().selectedItemProperty().isNull());
        bind.setOnAction(e -> openOrCreateBinding(shapeTable.getSelectionModel().getSelectedItem()));
        Label hint = new Label(tr("Benannte Shapes der Vorlage. Namen vergibt man in PowerPoint im Auswahlbereich "
                + "(Start → Anordnen → Auswahlbereich oder Alt+F10)."));
        hint.setWrapText(true);
        hint.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
        VBox box = new VBox(10, hint, shapeTable, bind);
        box.setPadding(new Insets(16, 4, 16, 4));
        VBox.setVgrow(shapeTable, Priority.ALWAYS);
        return box;
    }

    /** Vorhandenes Binding des Shapes öffnen oder ein neues mit passendem Typ anlegen. */
    private void openOrCreateBinding(ShapeInfo info) {
        Optional<Binding> existing = model.bindings.stream().filter(b -> info.name().equals(b.shape)).findFirst();
        if (existing.isPresent()) {
            bindingFilter.clear();
            tabs.getSelectionModel().select(1);
            bindingTable.getSelectionModel().select(existing.get());
        } else {
            addBinding(info);
        }
    }

    // --- Folienvorschau (F14) ------------------------------------------------------------------

    private Node buildPreview() {
        Button prev = new Button(null, Icons.of(Feather.CHEVRON_LEFT));
        prev.setId("previewPrev");
        prev.setTooltip(new Tooltip(tr("Vorige Folie")));
        prev.setOnAction(e -> showSlide(previewSlide - 1));
        Button next = new Button(null, Icons.of(Feather.CHEVRON_RIGHT));
        next.setId("previewNext");
        next.setTooltip(new Tooltip(tr("Nächste Folie")));
        next.setOnAction(e -> showSlide(previewSlide + 1));
        slideLabel.setId("previewLabel");
        slideLabel.setMinWidth(110);
        slideLabel.setAlignment(Pos.CENTER);
        HBox legend = new HBox(14, legend("shape-bound", tr("gebunden")), legend("shape-unbound",
                tr("nicht gebunden")), legend("shape-manual", tr("manuell gepflegt")));
        legend.setAlignment(Pos.CENTER_LEFT);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        withData.setId("previewWithData");
        withData.setTooltip(new Tooltip(tr("Probelauf mit den Testwerten aus dem Reiter Bindings und Vorschau des"
                + " Ergebnisses; es wird nichts im Ausgabeordner gespeichert")));
        withData.selectedProperty().addListener((o, a, on) -> {
            if (current == null || model == null) {
                return;
            }
            if (on) {
                previewWithData();
            } else {
                dataInfo.setText("");
                resetPreview(templatePath());
            }
        });
        dataInfo.setId("previewDataInfo");
        dataInfo.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
        withData.setMinWidth(Region.USE_PREF_SIZE);
        dataInfo.setWrapText(true);
        dataInfo.managedProperty().bind(dataInfo.textProperty().isEmpty().not());
        dataInfo.visibleProperty().bind(dataInfo.managedProperty());
        HBox toolbar = new HBox(8, prev, slideLabel, next, withData, spacer, legend);
        toolbar.setAlignment(Pos.CENTER_LEFT);

        slideImage.setPreserveRatio(true);
        slideImage.setFitWidth(PREVIEW_WIDTH);
        slideImage.setSmooth(true);
        slideOverlay.setPickOnBounds(false);
        javafx.scene.layout.StackPane stage = new javafx.scene.layout.StackPane(slideImage, slideOverlay);
        stage.setAlignment(Pos.TOP_LEFT);
        stage.getStyleClass().add("slide-stage");
        stage.setMaxWidth(Region.USE_PREF_SIZE);
        // Folie samt Kästen auf die verfügbare Breite skalieren (Group übernimmt die skalierten Maße ins Layout)
        javafx.scene.Group scaled = new javafx.scene.Group(stage);
        ScrollPane scroll = new ScrollPane(scaled);
        scroll.getStyleClass().add(Tweaks.EDGE_TO_EDGE);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.viewportBoundsProperty().addListener((o, a, bounds) -> {
            double factor = Math.min(1.0, Math.max(0.2, (bounds.getWidth() - 4) / PREVIEW_WIDTH));
            stage.setScaleX(factor);
            stage.setScaleY(factor);
        });
        VBox.setVgrow(scroll, Priority.ALWAYS);

        boxInfo.setId("previewShapeInfo");
        boxInfo.setWrapText(true);
        boxAction.setId("previewAction");
        boxAction.setVisible(false);
        boxRename.setId("previewRename");
        boxRename.setText(tr("Umbenennen"));
        boxRename.setGraphic(Icons.of(Feather.EDIT_3));
        boxRename.setTooltip(new Tooltip(tr("Shape in der Vorlage umbenennen; Bindings werden angepasst")));
        boxRename.setVisible(false);
        previewHint.setText(slideHint);
        Label hint = previewHint;
        hint.setWrapText(true);
        hint.setMinHeight(Region.USE_PREF_SIZE);
        hint.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
        HBox info = new HBox(12, boxInfo, boxAction, boxRename);
        info.setMinHeight(Region.USE_PREF_SIZE);
        info.setAlignment(Pos.CENTER_LEFT);
        VBox box = new VBox(10, toolbar, dataInfo, scroll, info, hint);
        box.setPadding(new Insets(16, 4, 16, 4));
        return box;
    }

    private static HBox legend(String style, String text) {
        javafx.scene.shape.Rectangle swatch = new javafx.scene.shape.Rectangle(14, 10);
        swatch.getStyleClass().addAll("shape-box", style);
        Label label = new Label(text);
        label.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
        HBox h = new HBox(6, swatch, label);
        h.setAlignment(Pos.CENTER_LEFT);
        return h;
    }

    private Path templatePath() {
        return current.presentation().baseDir().resolve(model.template == null ? "" : model.template).normalize();
    }

    /** Probelauf in ein temporäres Verzeichnis mit dem aktuellen (auch ungespeicherten) Stand; Vorschau davon. */
    private void previewWithData() {
        Map<String, String> values = new LinkedHashMap<>();
        Map<String, Object> samples = sampleValues();
        for (Parameter p : model.parameters) {
            if (PresentationModel.blank(p.name) == null) {
                continue;
            }
            TextField field = testInputs.get(p.name);
            String raw = field == null ? null : PresentationModel.blank(field.getText());
            Object sample = samples.get(p.name);
            values.put(p.name.strip(), raw != null ? raw : sample instanceof LocalDate d ? RunView.GERMAN_DATE.format(d)
                    : String.valueOf(sample));
        }
        LoadedPresentation presentation = new LoadedPresentation(model.toConfig(), current.presentation().configFile());
        DataSourcesConfig sourcesForRun;
        try {
            sourcesForRun = testDataSources();
        } catch (ConfigException e) {
            dataInfo.setText(tr("Datenquellen fehlerhaft: %s", String.join("; ", e.problems())));
            return;
        }
        boolean runUsedUnsaved = unsavedDataSources.get().isPresent();
        dataInfo.setText(tr("Probelauf …"));
        Task<RunResult> task = new Task<>() {
            @Override
            protected RunResult call() throws Exception {
                Path dir = java.nio.file.Files.createTempDirectory("ppt-updater-vorschau-");
                dir.toFile().deleteOnExit();
                return new PptUpdater(config -> new DataSources(config, Connectors.factory(passwords)),
                        java.time.Clock.systemDefaultZone()).run(new RunRequest(presentation,
                        sourcesForRun, values, dir, true));
            }
        };
        task.setOnSucceeded(e -> {
            if (!withData.isSelected()) {
                return;
            }
            RunResult r = task.getValue();
            r.output().toFile().deleteOnExit();
            r.reportFile().toFile().deleteOnExit();
            dataInfo.setText(tr("Mit Daten: %s · %s", values.entrySet().stream()
                    .map(v -> v.getKey() + " = " + v.getValue()).collect(java.util.stream.Collectors.joining(", ")),
                    StatusLabels.text(r.report().status())) + (runUsedUnsaved ? " · " + tr("ungespeicherte Datenquellen")
                    : ""));
            resetPreview(r.output());
        });
        task.setOnFailed(e -> {
            Throwable ex = task.getException();
            dataInfo.setText(tr("Probelauf nicht möglich: %s", ex instanceof RunException run
                    ? String.join("; ", run.problems()) : ex.getMessage()));
            withData.setSelected(false);
        });
        executor.execute(task);
    }

    private void resetPreview(Path template) {
        int start = resetSlide;
        resetSlide = 1;
        previewTemplate = template;
        slideImages.clear();
        slideBoxes.clear();
        previewScale.clear();
        pageLabels.clear();
        previewSlide = start;
        previewSlides = 0;
        selectedBox = null;
        slideImage.setImage(null);
        slideOverlay.getChildren().clear();
        boxNodes.clear();
        boxInfo.setText("");
        boxAction.setVisible(false);
        boxRename.setVisible(false);
        if (tabs.getSelectionModel().getSelectedItem() == previewTab) {
            showSlide(start);
        }
    }

    /** Rendert die Folie im Hintergrund (zwischengespeichert) und zeichnet die Shapes ein. */
    private void showSlide(int number) {
        Path template = previewTemplate;
        double outputScale = getScene() != null && getScene().getWindow() != null
                ? Math.max(1.0, getScene().getWindow().getOutputScaleX()) : 1.0;
        if (template == null || !Files.isRegularFile(template)) {
            slideLabel.setText("–");
            boxInfo.setText(template == null ? "" : tr("Vorlage nicht gefunden: %s", template));
            return;
        }
        if (previewSlides > 0 && (number < 1 || number > previewSlides)) {
            return;
        }
        if (slideImages.containsKey(number)) {
            displaySlide(number);
            return;
        }
        slideLabel.setText(tr("Lade …"));
        Task<Object[]> task = new Task<>() {
            @Override
            protected Object[] call() throws Exception {
                try (TemplatePreview preview = TemplatePreview.open(template)) {
                    int n = Math.max(1, Math.min(number, preview.pageCount()));
                    // auf HiDPI-Bildschirmen (125/150 %) mit höherer Auflösung rendern, angezeigt in PREVIEW_WIDTH
                    int pixels = (int) Math.round(PREVIEW_WIDTH * outputScale);
                    return new Object[] {n, preview.pageCount(), toFx(preview.render(n, pixels)),
                        preview.shapes(n), preview.pageSize(n).getWidth(), preview.pageLabel(n),
                        preview.canRename()};
                }
            }
        };
        task.setOnSucceeded(e -> {
            if (!template.equals(previewTemplate)) {
                return;
            }
            Object[] r = task.getValue();
            int n = (Integer) r[0];
            previewSlides = (Integer) r[1];
            slideImages.put(n, (javafx.scene.image.Image) r[2]);
            @SuppressWarnings("unchecked")
            List<SlidePreview.ShapeBox> list = (List<SlidePreview.ShapeBox>) r[3];
            slideBoxes.put(n, list);
            previewScale.put(n, PREVIEW_WIDTH / (Double) r[4]);
            pageLabels.put(n, (String) r[5]);
            previewCanRename = (Boolean) r[6];
            previewHint.setText(previewCanRename ? slideHint : documentHint);
            displaySlide(n);
        });
        task.setOnFailed(e -> {
            slideLabel.setText("–");
            boxInfo.setText(tr("Vorschau nicht möglich: %s", task.getException().getMessage()));
        });
        executor.execute(task);
    }

    /** Maßstab je Seite (Excel-Blätter sind unterschiedlich breit), Beschriftung je Seite. */
    private final Map<Integer, Double> previewScale = new java.util.HashMap<>();
    private final Map<Integer, String> pageLabels = new java.util.HashMap<>();
    /** Ob sich Ziele der Vorschau umbenennen lassen (nur PowerPoint). */
    private boolean previewCanRename;
    private final Label previewHint = new Label();
    private final String slideHint = tr("Vorschau mit Apache POI; Charts werden nur als Fläche angezeigt. Ein"
            + " Klick auf ein Shape öffnet sein Binding oder legt eines an; „Umbenennen“ ändert seinen Namen in der"
            + " Vorlage. „Mit Daten“ zeigt das Ergebnis eines Probelaufs.");
    private final String documentHint = tr("Vereinfachte Vorschau: Schriften, Seitenumbrüche und Charts können"
            + " von Excel und Word abweichen. Ein Klick auf ein Ziel öffnet sein Binding oder legt eines an; umbenennen"
            + " lassen sich Ziele nur in Excel bzw. Word. „Mit Daten“ zeigt das Ergebnis eines Probelaufs.");

    private void displaySlide(int number) {
        previewSlide = number;
        slideLabel.setText(pageLabels.getOrDefault(number, tr("Folie %d von %d", number, previewSlides)));
        slideImage.setImage(slideImages.get(number));
        double previewScale = this.previewScale.getOrDefault(number, 1.0);
        slideOverlay.getChildren().clear();
        boxNodes.clear();
        for (SlidePreview.ShapeBox box : slideBoxes.get(number)) {
            javafx.scene.shape.Rectangle r = new javafx.scene.shape.Rectangle(box.x() * previewScale,
                    box.y() * previewScale, Math.max(4, box.width() * previewScale),
                    Math.max(4, box.height() * previewScale));
            r.setId("box-" + box.name());
            r.getStyleClass().add("shape-box");
            Tooltip.install(r, new Tooltip(box.name() + " (" + StatusLabels.kind(box.kind()) + ")"));
            r.setOnMouseClicked(e -> selectBox(box));
            boxNodes.put(box.name(), r);
            slideOverlay.getChildren().add(r);
        }
        javafx.scene.image.Image img = slideImage.getImage();
        slideOverlay.setPrefSize(PREVIEW_WIDTH, PREVIEW_WIDTH * img.getHeight() / img.getWidth());
        refreshBoxes();
        String select = resetSelect;
        resetSelect = null;
        if (select != null) {
            slideBoxes.get(number).stream().filter(b -> b.name().equals(select)).findFirst().ifPresent(this::selectBox);
        }
    }

    /** Färbt die Kästen nach Binding-Status ein. */
    private void refreshBoxes() {
        if (model == null) {
            return;
        }
        boxNodes.forEach((name, r) -> {
            Optional<Binding> b = model.bindings.stream().filter(x -> name.equals(x.shape)).findFirst();
            r.getStyleClass().removeAll("shape-bound", "shape-unbound", "shape-manual", "shape-selected");
            r.getStyleClass().add(b.isEmpty() ? "shape-unbound" : b.get().manual ? "shape-manual" : "shape-bound");
            if (name.equals(selectedBox)) {
                r.getStyleClass().add("shape-selected");
            }
        });
    }

    private void selectBox(SlidePreview.ShapeBox box) {
        selectedBox = box.name();
        refreshBoxes();
        Optional<Binding> b = model.bindings.stream().filter(x -> box.name().equals(x.shape)).findFirst();
        ShapeInfo info = new ShapeInfo(box.name(), box.kind(), List.of(previewSlide));
        boxInfo.setText(box.name() + " · " + StatusLabels.kind(box.kind()) + " · " + b.map(x -> x.manual
                ? tr("gebunden als %s (manuell)", typeLabel(x.type)) : tr("gebunden als %s", typeLabel(x.type)))
                .orElse(tr("nicht gebunden")));
        boxAction.setVisible(b.isPresent() || info.suggestedType() != null);
        boxAction.setText(b.isPresent() ? tr("Binding öffnen") : tr("Binding anlegen"));
        boxAction.setGraphic(Icons.of(b.isPresent() ? Feather.EDIT_2 : Feather.LINK));
        boxAction.setOnAction(e -> openOrCreateBinding(info));
        // umbenennen nur in der Vorlage selbst, nicht in der Vorschau eines Probelaufs
        boxRename.setVisible(previewCanRename && templatePath().equals(previewTemplate));
        boxRename.setOnAction(e -> renameShape(box));
    }

    /**
     * Benennt das Shape in der Vorlage um. Befüllt ein Binding (auch einer anderen Präsentation mit derselben
     * Vorlage) den Namen, werden alle Vorkommen umbenannt und die Bindings angepasst; sonst nur das Shape auf
     * dieser Folie (z. B. „Titel 1“ von PowerPoint, das es auf vielen Folien gibt).
     */
    private void renameShape(SlidePreview.ShapeBox box) {
        Path template = templatePath();
        if (model == null || !template.equals(previewTemplate)) {
            return;
        }
        String oldName = box.name();
        int slide = previewSlide;
        if (dirty.get()) {
            if (!dialogs.confirm(tr("Präsentation speichern?"),
                    tr("Vor dem Umbenennen werden die Änderungen an „%s“ gespeichert.", current.displayName()),
                    tr("Speichern"))) {
                return;
            }
            resetSlide = slide;
            resetSelect = oldName;
            if (!save()) {
                resetSlide = 1;
                resetSelect = null;
                return;
            }
        }
        Optional<String> answer = dialogs.askText(tr("Shape umbenennen"), tr("Neuer Name für „%s“:", oldName),
                oldName);
        if (answer.isEmpty() || answer.get().strip().equals(oldName)) {
            return;
        }
        try {
            List<String> users = workspace.shapeUsages(template, oldName);
            boolean allSlides = !users.isEmpty();
            if (allSlides) {
                List<Integer> slides = shapes.stream().filter(s -> s.name().equals(oldName)).findFirst()
                        .map(ShapeInfo::slides).orElse(List.of(slide));
                if (!dialogs.confirm(tr("Shape „%s“ umbenennen?", oldName),
                        tr("Umbenannt wird auf den Folien %s. Angepasst werden die Bindings in: %s",
                                slides.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(", ")),
                                String.join(", ", users)), tr("Umbenennen"))) {
                    return;
                }
            }
            ShapeRenamer.Result result = ShapeRenamer.rename(template, slide, oldName, answer.get(), allSlides);
            int changed = allSlides ? workspace.renameShapeReferences(template, oldName, result.newName()) : 0;
            resetSlide = slide;
            resetSelect = result.newName();
            reloadList(current.id());
            toasts.success(changed == 0 ? tr("Shape umbenannt in „%s“.", result.newName())
                    : tr("Shape umbenannt in „%s“; Bindings in %d Präsentation(en) angepasst.", result.newName(),
                    changed));
        } catch (IOException | IllegalArgumentException e) {
            resetSlide = 1;
            resetSelect = null;
            showBanner(tr("Shape nicht umbenannt: %s", e.getMessage()), Styles.DANGER);
        }
    }

    /** AWT-Bild in ein JavaFX-Bild umwandeln (ohne javafx.swing). */
    private static javafx.scene.image.Image toFx(java.awt.image.BufferedImage image) {
        int w = image.getWidth();
        int h = image.getHeight();
        int[] pixels = image.getRGB(0, 0, w, h, null, 0, w);
        javafx.scene.image.WritableImage fx = new javafx.scene.image.WritableImage(w, h);
        fx.getPixelWriter().setPixels(0, 0, w, h, javafx.scene.image.PixelFormat.getIntArgbInstance(), pixels, 0, w);
        return fx;
    }

    private String bindingOf(ShapeInfo info) {
        if (model == null) {
            return "";
        }
        return model.bindings.stream().filter(b -> info.name().equals(b.shape)).findFirst()
                .map(b -> b.manual ? tr("%s (manuell)", typeLabel(b.type)) : typeLabel(b.type)).orElse("–");
    }

    // --- Speichern und Prüfen -----------------------------------------------------------------

    /** Datenquelle in der Binding-Tabelle; bei Bibliotheks-Abfragen ohne eigene die der Bibliothek. */
    private String sourceLabel(Binding b) {
        if (b.source != null) {
            return b.source;
        }
        if (PresentationModel.blank(b.libraryQuery) != null) {
            var q = library().find(b.libraryQuery.strip()).query();
            if (q != null && q.source() != null) {
                return tr("%s (Bibliothek)", q.source());
            }
        }
        return "–";
    }

    /**
     * Datenquellen zum Ausprobieren (Testabfrage, Tabellenliste, Serienwerte, Vorschau mit Daten): der ungespeicherte
     * Stand der Seite Datenquellen, sonst die gespeicherte Datei. Lauf und Prüfung nutzen immer die Datei.
     */
    private DataSourcesConfig testDataSources() throws ConfigException {
        Optional<DataSourcesConfig> unsaved = unsavedDataSources.get();
        if (unsaved.isEmpty()) {
            return workspace.loadDataSources();
        }
        var loader = new com.pptupdater.core.config.ConfigLoader();
        return unsaved.get().withColors(loader.loadColors(workspace.colorsFile()))
                .withLibrary(loader.loadLibrary(workspace.librariesFile()));
    }

    /** Abfrage-Bibliothek des Arbeitsverzeichnisses; einmal geladen, neu nach {@link #refreshSources()}. */
    private QueryLibrary library() {
        if (library == null) {
            try {
                library = new com.pptupdater.core.config.ConfigLoader().loadLibrary(workspace.librariesFile());
            } catch (ConfigException e) {
                // bibliotheken.json fehlerhaft: die Prüfung meldet es
                library = QueryLibrary.EMPTY;
            }
        }
        return library;
    }

    /** Prüfung wie beim Lauf, dazu: Shapes, die in der Vorlage fehlen. */
    List<String> problems() {
        List<String> problems = new ArrayList<>();
        PresentationConfig config = model.toConfig();
        try {
            problems.addAll(new ConfigValidator().validate(config, workspace.loadDataSources()));
        } catch (ConfigException e) {
            problems.add(tr("Datenquellen fehlerhaft: %s", String.join("; ", e.problems())));
        }
        if (shapesError != null) {
            problems.add(shapesError);
        } else {
            for (Binding b : model.bindings) {
                if (PresentationModel.blank(b.shape) != null && shapes.stream().noneMatch(s -> s.name().equals(b.shape))) {
                    problems.add(tr("Binding '%s': Shape nicht in der Vorlage gefunden", b.shape));
                }
            }
        }
        return problems;
    }

    /** Hinweise, die einen Lauf nicht verhindern (z. B. Spalten, die die Bibliotheks-Abfrage nicht beschreibt). */
    List<String> hints() {
        try {
            return new ConfigValidator().hints(model.toConfig(), workspace.loadDataSources());
        } catch (ConfigException e) {
            return List.of();
        }
    }

    private static String bullets(List<String> lines) {
        return lines.stream().map(l -> "• " + l).collect(Collectors.joining("\n"));
    }

    /** Strg+Enter im Reiter Bindings: Abfrage des gewählten Bindings testen. */
    @Override
    public boolean run() {
        if (model == null || !"tab-bindings".equals(tabs.getSelectionModel().getSelectedItem().getId())
                || bindingTable.getSelectionModel().getSelectedItem() == null) {
            return false;
        }
        testQuery();
        return true;
    }

    @Override
    public boolean save() {
        if (model == null || !dirty.get()) {
            return false;
        }
        if (FileStamps.changedSince(current.file(), loadedStamp)
                && !FileStamps.confirmOverwrite(dialogs, tr("Die Präsentation „%s“", current.displayName()))) {
            return false;
        }
        try {
            commitUndoStep();
            queryFiles.writeAll();
            workspace.savePresentation(current.id(), model.toConfig());
            loadedStamp = FileStamps.of(current.file());
            dirty.set(false);
            keepHistory = true;
            List<String> problems = problems();
            String id = current.id();
            PresentationConfig saved = model.toConfig();
            // Auswahl, Filter und Eingabefeld merken, damit nach dem Neuladen direkt weitergearbeitet werden kann
            Binding selected = bindingTable.getSelectionModel().getSelectedItem();
            int bindingIndex = selected == null ? 0 : Math.max(0, model.bindings.indexOf(selected));
            Node focusOwner = getScene() == null ? null : getScene().getFocusOwner();
            Node focus = focusOwner != null && isInEditor(focusOwner) ? focusOwner : lastEditorFocus;
            int caret = focus == null ? -1 : caretOf(focus);
            reloadList(id, bindingIndex, bindingFilter.getText());
            keepHistory = false;
            savedSnapshot = saved;
            restoreFocus(focus, caret);
            if (problems.isEmpty() && hints().isEmpty()) {
                toasts.success(tr("Gespeichert. Die Präsentation ist bereit zum Ausführen."));
            } else {
                showProblems(problems, true);
            }
            return true;
        } catch (IOException e) {
            showBanner(tr("Speichern fehlgeschlagen: %s", e.getMessage()), Styles.DANGER);
            return false;
        }
    }

    /** Gibt dem Eingabefeld den Fokus zurück und stellt die Cursorposition wieder her. */
    private void restoreFocus(Node focus, int caret) {
        if (focus == null || focus.getScene() == null) {
            return;
        }
        javafx.application.Platform.runLater(() -> {
            if (!focus.isVisible() || focus.isDisabled() || focus.getScene() == null) {
                return;
            }
            focus.requestFocus();
            if (caret >= 0 && focus instanceof javafx.scene.control.TextInputControl t) {
                t.positionCaret(Math.min(caret, t.getLength()));
            } else if (caret >= 0 && focus instanceof org.fxmisc.richtext.CodeArea a) {
                a.moveTo(Math.min(caret, a.getLength()));
                a.requestFollowCaret();
            }
        });
    }

    private static int caretOf(Node node) {
        if (node instanceof javafx.scene.control.TextInputControl t) {
            return t.getCaretPosition();
        }
        if (node instanceof org.fxmisc.richtext.CodeArea a) {
            return a.getCaretPosition();
        }
        return -1;
    }

    private void showProblems(List<String> problems, boolean saved) {
        if (problems.isEmpty()) {
            List<String> hints = hints();
            if (hints.isEmpty()) {
                showBanner(tr("Keine Probleme gefunden."), Styles.SUCCESS);
            } else {
                showBanner((saved ? tr("Gespeichert. Hinweise:\n%s", bullets(hints))
                        : tr("Keine Probleme gefunden. Hinweise:\n%s", bullets(hints))), Styles.WARNING);
            }
            return;
        }
        showBanner((saved ? tr("Gespeichert, aber noch nicht lauffähig:\n") : tr("Probleme:\n"))
                + problems.stream().map(p -> "• " + p).collect(Collectors.joining("\n")), Styles.WARNING);
    }

    private void showBanner(String text, String style) {
        banner.setText(text);
        banner.getStyleClass().setAll("label", "result-banner", switch (style) {
            case Styles.SUCCESS -> "banner-success";
            case Styles.WARNING -> "banner-warning";
            default -> "banner-danger";
        });
        banner.setVisible(true);
        banner.setManaged(true);
    }

    private void hideBanner() {
        banner.setVisible(false);
        banner.setManaged(false);
    }

    // --- Hilfen ------------------------------------------------------------------------------

    /** Prozentangabe („10“ oder „10 %“) als Anteil (0.1); leer oder ungültig: {@code null}. */
    static Double percent(String text) {
        String t = PresentationModel.blank(text) == null ? null : text.replace("%", "").strip().replace(',', '.');
        try {
            return t == null || t.isEmpty() ? null : new java.math.BigDecimal(t).movePointLeft(2).doubleValue();
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Zahl aus einem Eingabefeld (Komma oder Punkt); leer oder ungültig = {@code null}. */
    private static Double number(String text) {
        try {
            return PresentationModel.blank(text) == null ? null : Double.valueOf(text.strip().replace(',', '.'));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static String slideModeLabel(com.pptupdater.core.config.SlideMode m) {
        if (m == null) {
            return "";
        }
        return switch (m) {
            case REMOVE -> tr("entfernen, wenn leer oder 0");
            case HIDE -> tr("ausblenden, wenn leer oder 0");
            case REPEAT -> tr("je Zeile vervielfältigen");
            case MOVE -> tr("an Position verschieben");
        };
    }

    private static String slideModeHint(com.pptupdater.core.config.SlideMode m) {
        if (m == null) {
            return "";
        }
        return switch (m) {
            case REMOVE -> tr("Die Folie wird entfernt, wenn die Abfrage keine Zeilen oder als ersten Wert leer, 0 "
                    + "oder falsch liefert.");
            case HIDE -> tr("Wie entfernen, aber die Folie bleibt ausgeblendet in der Datei.");
            case REPEAT -> tr("Eine Folie je Ergebniszeile; die Spalten der Zeile stehen den anderen Bindings dieser "
                    + "Folie als Platzhalter {spalte} und Parameter :spalte zur Verfügung.");
            case MOVE -> tr("Der erste Wert ist die neue Position der Folie (1 = erste Folie).");
        };
    }

    static String typeLabel(BindingType t) {
        if (t == null) {
            return "";
        }
        return switch (t) {
            case TEXT -> tr("Text");
            case TABLE -> tr("Tabelle");
            case CHART -> tr("Chart");
            case SLIDE -> tr("Folie");
            case IMAGE -> tr("Bild");
            case SHAPE -> tr("Form");
        };
    }

    private static <T> StringConverter<T> converter(Function<T, String> toString) {
        return new StringConverter<>() {
            @Override
            public String toString(T value) {
                return value == null ? "" : toString.apply(value);
            }

            @Override
            public T fromString(String string) {
                return null;
            }
        };
    }
}
