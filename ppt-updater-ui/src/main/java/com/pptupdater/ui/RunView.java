package com.pptupdater.ui;

import atlantafx.base.theme.Styles;
import atlantafx.base.theme.Tweaks;
import com.pptupdater.core.PptUpdater;
import com.pptupdater.core.data.DataSources;
import com.pptupdater.core.data.Connectors;
import com.pptupdater.core.secret.PasswordResolver;
import com.pptupdater.core.config.ConfigException;
import com.pptupdater.core.config.LoadedPresentation;
import com.pptupdater.core.config.ParameterType;
import com.pptupdater.core.run.BindingResult;
import com.pptupdater.core.pdf.PdfConverter;
import com.pptupdater.core.run.BindingStatus;
import com.pptupdater.core.run.Cancellation;
import com.pptupdater.core.report.ExcelReportExporter;
import com.pptupdater.core.report.RunReports;
import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.run.RunException;
import com.pptupdater.core.run.SeriesListener;
import com.pptupdater.core.run.SeriesRunner;
import com.pptupdater.core.run.RunReport;
import com.pptupdater.core.run.RunListener;
import com.pptupdater.core.run.RunRequest;
import com.pptupdater.core.run.RunResult;
import com.pptupdater.core.workspace.PresentationEntry;
import com.pptupdater.core.workspace.Workspace;
import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.stream.Collectors;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;
import org.kordamp.ikonli.feather.Feather;

import static com.pptupdater.core.i18n.I18n.tr;

/**
 * Page "Run" for the business user (F15–F17): choose a presentation, set parameters, start the run,
 * check the report and open the result.
 */
final class RunView extends SplitPane implements Refreshable, PageActions, RibbonPage {

    static final DateTimeFormatter GERMAN_DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    static final DateTimeFormatter START_TIME = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");

    private final Workspace workspace;
    private final AppSettings settings;
    private final FileOpener opener;
    private final Executor executor;

    private final ListView<PresentationEntry> list = new ListView<>();
    private final VBox detail = new VBox(16);
    private final Map<String, Node> inputs = new LinkedHashMap<>();
    private final Button runButton = new Button(tr("Präsentation erzeugen"), Icons.of(Feather.PLAY));
    private final Button cancelButton = new Button(tr("Abbrechen"), Icons.of(Feather.X_SQUARE));
    private Cancellation cancellation;
    private final ProgressBar progress = new ProgressBar(0);
    private final Label progressText = new Label();
    private final VBox resultBox = new VBox(16);
    private final TableView<BindingResult> table = new TableView<>();
    private final TextArea bindingDetail = new TextArea();
    private final ListView<RunReports.Stored> history = new ListView<>();
    private final javafx.scene.control.CheckBox seriesToggle = new javafx.scene.control.CheckBox();
    private final Label exportInfo = new Label();
    private final Dialogs dialogs;
    private final PasswordResolver passwords;
    private final Runnable openPresentations;
    private final Toasts toasts;

    /** Last shown result (for "Open", "Folder", "Excel report" in the ribbon). */
    record Shown(RunReport report, Path output, Path reportFile) {
    }

    private final javafx.beans.property.ObjectProperty<Shown> shown = new javafx.beans.property.SimpleObjectProperty<>();
    private final javafx.beans.property.StringProperty status = new SimpleStringProperty(StatusBar.ready());
    private final javafx.beans.property.StringProperty selection = new SimpleStringProperty("");
    private List<RibbonGroup> ribbonGroups;

    RunView(Workspace workspace, AppSettings settings, FileOpener opener, Executor executor, Dialogs dialogs,
            PasswordResolver passwords, Runnable openPresentations, Toasts toasts) {
        this.openPresentations = openPresentations;
        this.toasts = toasts;
        this.dialogs = dialogs;
        this.passwords = passwords;
        this.workspace = workspace;
        this.settings = settings;
        this.opener = opener;
        this.executor = executor;
        getStyleClass().add("run-view");

        list.setId("presentationList");
        list.setPlaceholder(Ui.emptyHint(Feather.FILE_TEXT, tr("Keine Präsentationen")));
        list.setCellFactory(v -> new PresentationCell());
        list.getSelectionModel().selectedItemProperty().addListener((obs, old, sel) -> showDetail(sel));
        Label listTitle = new Label(tr("Präsentationen"));
        listTitle.getStyleClass().addAll(Styles.TITLE_4);
        VBox left = new VBox(10, listTitle, list);
        left.getStyleClass().add("list-panel");
        left.setPadding(new Insets(24, 12, 24, 16));
        VBox.setVgrow(list, Priority.ALWAYS);
        left.setMinWidth(200);
        left.setMaxWidth(320);

        detail.getStyleClass().addAll("page", "content-area");
        javafx.scene.control.ScrollPane scroll = new javafx.scene.control.ScrollPane(detail);
        scroll.setId("runScroll");
        scroll.getStyleClass().add("content-area");
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add(Tweaks.EDGE_TO_EDGE);

        getItems().addAll(left, scroll);
        setDividerPositions(0.25);
        buildTable();
        buildHistory();
        ribbonGroups = buildRibbon();
        refresh();
    }

    // --- Ribbon and status bar ----------------------------------------------------------------

    private List<RibbonGroup> buildRibbon() {
        Button run = RibbonGroup.large("ribbonRun", tr("Präsentation erzeugen"), Feather.PLAY, this::run);
        run.getStyleClass().add("primary");
        run.disableProperty().bind(runButton.disableProperty().or(list.getSelectionModel().selectedItemProperty()
                .isNull()).or(list.disabledProperty()));
        RibbonGroup.tip(run, tr("Präsentation erzeugen"), tr("Strg+Enter"), tr("Vorlage mit den Laufparametern befüllen"
                + " und als neue Präsentation im Ausgabeordner speichern. Bei aktiviertem Serienlauf eine je Wert."));

        Button open = RibbonGroup.large("ribbonOpenResult", tr("Präsentation öffnen"), Feather.EXTERNAL_LINK,
                () -> opener.open(shown.get().output()));
        open.disableProperty().bind(javafx.beans.binding.Bindings.createBooleanBinding(() -> shown.get() == null
                || !java.nio.file.Files.exists(shown.get().output()), shown));
        RibbonGroup.tip(open, tr("Präsentation öffnen"), null, tr("Die erzeugte Präsentation in PowerPoint öffnen."));
        Button folder = RibbonGroup.small("ribbonResultFolder", tr("Ordner"), Feather.FOLDER,
                () -> opener.open(shown.get().output().getParent()));
        folder.disableProperty().bind(shown.isNull());
        RibbonGroup.tip(folder, tr("Ordner öffnen"), null, tr("Ordner mit Präsentation und Protokoll im Explorer öffnen."));
        Button export = RibbonGroup.small("ribbonExport", tr("Excel-Protokoll"), Feather.DOWNLOAD,
                () -> exportProtocol(shown.get().report(), shown.get().reportFile()));
        export.disableProperty().bind(shown.isNull());
        RibbonGroup.tip(export, tr("Excel-Protokoll"), null, tr("Protokoll des Laufs als Excel-Datei speichern."));
        Button[] pdfHolder = new Button[1];
        Button pdf = RibbonGroup.small("ribbonPdf", "PDF", Feather.FILE_TEXT,
                () -> exportPdf(shown.get().output(), pdfHolder[0]));
        pdfHolder[0] = pdf;
        pdf.disableProperty().bind(open.disableProperty());
        RibbonGroup.tip(pdf, tr("Als PDF speichern"), null, tr("Die erzeugte Präsentation zusätzlich als PDF neben der"
                + " Präsentation speichern und öffnen. Braucht LibreOffice."));

        Button output = RibbonGroup.large("ribbonOutputFolder", tr("Ausgabeordner"), Feather.FOLDER,
                () -> opener.open(workspace.outputDir()));
        RibbonGroup.tip(output, tr("Ausgabeordner öffnen"), null, tr("Alle erzeugten Präsentationen und Protokolle."));
        Button reload = RibbonGroup.large("ribbonRefresh", tr("Aktualisieren"), Feather.REFRESH_CW, this::refresh);
        RibbonGroup.tip(reload, tr("Aktualisieren"), "F5", tr("Präsentationen neu einlesen, z. B. nachdem jemand anderes"
                + " sie geändert hat."));
        Button edit = RibbonGroup.large("ribbonEditPresentation", tr("Bearbeiten"), Feather.EDIT, openPresentations);
        RibbonGroup.tip(edit, tr("Präsentation bearbeiten"), tr("Strg+2"), tr("Vorlage, Parameter und Bindings einrichten."));

        // context menus and double-click as in the Explorer
        var runItem = Ui.menuItem("menu-run", tr("Präsentation erzeugen"), Feather.PLAY, this::run);
        var editItem = Ui.menuItem("menu-edit", tr("Bearbeiten"), Feather.EDIT, openPresentations);
        Ui.contextMenu(list, () -> runItem.setDisable(run.isDisabled()), runItem, editItem);
        var openItem = Ui.menuItem("menu-openResult", tr("Präsentation öffnen"), Feather.EXTERNAL_LINK, open::fire);
        var folderItem = Ui.menuItem("menu-resultFolder", tr("Ordner öffnen"), Feather.FOLDER, folder::fire);
        var exportItem = Ui.menuItem("menu-export", tr("Excel-Protokoll …"), Feather.DOWNLOAD, export::fire);
        Ui.contextMenu(history, () -> {
            openItem.setDisable(open.isDisabled());
            folderItem.setDisable(folder.isDisabled());
            exportItem.setDisable(export.isDisabled());
        }, openItem, folderItem, exportItem);
        history.addEventHandler(javafx.scene.input.MouseEvent.MOUSE_CLICKED, e -> {
            if (e.getButton() == javafx.scene.input.MouseButton.PRIMARY && e.getClickCount() == 2
                    && !open.isDisabled()) {
                open.fire();
            }
        });
        var copyItem = Ui.menuItem("menu-copyRow", tr("Kopieren"), Feather.COPY, this::copySelectedBinding);
        Ui.contextMenu(table, () -> copyItem.setDisable(table.getSelectionModel().getSelectedItem() == null),
                copyItem);

        return List.of(new RibbonGroup(tr("Erzeugen"), run),
                new RibbonGroup(tr("Ergebnis"), open, RibbonGroup.stack(folder, export, pdf)),
                new RibbonGroup(tr("Ordner"), output, reload),
                new RibbonGroup(tr("Einrichten"), edit));
    }

    /** Report row with all details to the clipboard (Ctrl+C in the table). */
    private void copySelectedBinding() {
        BindingResult r = table.getSelectionModel().getSelectedItem();
        if (r != null) {
            javafx.scene.input.ClipboardContent content = new javafx.scene.input.ClipboardContent();
            content.putString(describe(r));
            javafx.scene.input.Clipboard.getSystemClipboard().setContent(content);
        }
    }

    @Override
    public List<RibbonGroup> ribbonGroups() {
        return ribbonGroups;
    }

    @Override
    public javafx.beans.value.ObservableValue<String> status() {
        return status;
    }

    @Override
    public javafx.beans.value.ObservableValue<String> detail() {
        return selection;
    }

    @Override
    public void refresh() {
        String selected = list.getSelectionModel().getSelectedItem() != null
                ? list.getSelectionModel().getSelectedItem().id() : settings.lastPresentation().orElse(null);
        try {
            list.setItems(FXCollections.observableArrayList(workspace.presentations()));
        } catch (IOException e) {
            list.setItems(FXCollections.observableArrayList());
            detail.getChildren().setAll(message(tr("Präsentationen nicht lesbar: %s", e.getMessage()), Styles.DANGER));
            return;
        }
        list.getItems().stream().filter(e -> e.id().equals(selected)).findFirst()
                .or(() -> list.getItems().stream().findFirst())
                .ifPresentOrElse(e -> list.getSelectionModel().select(e), () -> showDetail(null));
    }

    // --- Detail: parameters and start -----------------------------------------------------------

    private void showDetail(PresentationEntry entry) {
        inputs.clear();
        resultBox.getChildren().clear();
        shown.set(null);
        selection.set(entry == null ? "" : entry.displayName() + (entry.isValid()
                ? "  ·  " + tr("%d Bindings", entry.presentation().config().bindings().size()) : ""));
        if (entry == null) {
            Button go = new Button(tr("Zu den Präsentationen"), Icons.of(Feather.ARROW_RIGHT));
            go.setId("goToPresentations");
            go.setOnAction(e -> openPresentations.run());
            detail.getChildren().setAll(Ui.emptyState(Feather.FILE_PLUS, tr("Noch keine Präsentation"),
                    tr("Unter „Präsentationen“ eine PowerPoint-Vorlage hinterlegen und ihre Shapes mit Abfragen"
                            + " verbinden. Danach lässt sie sich hier mit einem Klick erzeugen."), go));
            return;
        }
        settings.setLastPresentation(entry.id());
        Label title = new Label(entry.displayName());
        title.setId("presentationTitle");
        if (!entry.isValid()) {
            detail.getChildren().setAll(Ui.pageHeader(title, null),
                    message(tr("Konfiguration fehlerhaft: %s", entry.error()), Styles.DANGER));
            return;
        }
        LoadedPresentation p = entry.presentation();
        Label info = Ui.subtitle(tr("Vorlage %s", p.templatePath().getFileName()) + "  ·  "
                + tr("%d Bindings", p.config().bindings().size())
                + (p.config().series() != null ? "  ·  " + tr("Serienlauf möglich") : ""));

        GridPane form = new GridPane();
        form.setHgap(12);
        form.setVgap(10);
        form.getColumnConstraints().addAll(new ColumnConstraints(140), new ColumnConstraints(220));
        int row = 0;
        for (Map.Entry<String, ParameterType> param : p.config().parameters().entrySet()) {
            Node input = input(entry.id(), param.getKey(), param.getValue(),
                    p.config().defaults().get(param.getKey()));
            inputs.put(param.getKey(), input);
            Label label = new Label(label(param.getKey()));
            label.setLabelFor(input);
            form.addRow(row++, label, input);
        }
        var series = p.config().series();
        seriesToggle.setId("seriesToggle");
        seriesToggle.setSelected(false);
        seriesToggle.setVisible(series != null);
        seriesToggle.setManaged(series != null);
        if (series != null) {
            seriesToggle.setText(series.values().isEmpty()
                    ? tr("Serienlauf: eine Präsentation je %s (Werte aus Abfrage)", label(series.parameter()))
                    : tr("Serienlauf: eine Präsentation je %s (%d Werte)", label(series.parameter()),
                            series.values().size()));
            Node seriesInput = inputs.get(series.parameter());
            if (seriesInput != null) {
                seriesInput.disableProperty().bind(seriesToggle.selectedProperty());
            }
            runButton.textProperty().bind(javafx.beans.binding.Bindings.when(seriesToggle.selectedProperty())
                    .then(tr("Serie erzeugen")).otherwise(tr("Präsentation erzeugen")));
        } else {
            runButton.textProperty().unbind();
            runButton.setText(tr("Präsentation erzeugen"));
        }
        Node params = p.config().parameters().isEmpty()
                ? message(tr("Diese Präsentation hat keine Laufparameter."), Styles.TEXT_MUTED) : form;

        runButton.getStyleClass().setAll("button", Styles.ACCENT, Styles.LARGE);
        runButton.setId("runButton");
        runButton.setDefaultButton(true);
        runButton.setTooltip(new Tooltip(tr("Strg+Enter")));
        runButton.setDisable(false);
        runButton.setOnAction(e -> start(entry));
        progress.setVisible(false);
        progress.setPrefWidth(260);
        progressText.setText("");
        progressText.getStyleClass().add(Styles.TEXT_MUTED);
        cancelButton.setId("cancelRun");
        cancelButton.setTooltip(new Tooltip(tr("Laufende Abfrage abbrechen; es wird keine Präsentation geschrieben")));
        cancelButton.setOnAction(e -> cancelRun());
        showCancel(false);
        HBox actions = new HBox(14, runButton, cancelButton, new VBox(4, progress, progressText));
        actions.setAlignment(Pos.CENTER_LEFT);

        Path root = workspace.root();
        String shortOutput = (root.getFileName() != null ? root.getFileName() + "/" : "")
                + root.relativize(workspace.outputDir()).toString().replace('\\', '/');
        Label outputHint = new Label(tr("Ergebnis wird gespeichert in: %s", shortOutput), Icons.of(Feather.FOLDER));
        outputHint.setTooltip(new Tooltip(workspace.outputDir().toString()));
        outputHint.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);

        loadHistory(entry);

        VBox paramCard = Ui.card(tr("Laufparameter"), null, params, seriesToggle, actions, outputHint);
        VBox historyCard = Ui.card(tr("Verlauf"), tr("Frühere Läufe dieser Präsentation; Auswahl zeigt Ergebnis"
                + " und Protokoll."), history);
        detail.getChildren().setAll(Ui.pageHeader(title, info), paramCard, resultBox, historyCard);
    }

    /**
     * Initial value of a parameter: a relative date as suggested value (e.g. endOfMonth(-1)) always applies so
     * that it moves with time; otherwise the last used value, otherwise the suggested value.
     */
    static String suggestion(ParameterType type, String last, String defaultValue) {
        if (defaultValue != null && type == ParameterType.DATE && ParameterType.isRelativeDate(defaultValue)) {
            return defaultValue;
        }
        return last != null && !last.isBlank() ? last : defaultValue;
    }

    private Node input(String id, String name, ParameterType type, String defaultValue) {
        String last = suggestion(type, settings.lastParameter(id, name).orElse(null), defaultValue);
        if (type == ParameterType.DATE) {
            DatePicker picker = new DatePicker();
            picker.setConverter(new GermanDateConverter());
            picker.setPromptText(tr("TT.MM.JJJJ"));
            picker.setTooltip(new Tooltip(tr("Datum als TT.MM.JJJJ oder relativ, z. B. endOfMonth(-1), "
                    + "endOfQuarter(-1), today")));
            picker.setValue(parseDate(last).orElse(defaultReportingDate(LocalDate.now())));
            picker.setId("param-" + name);
            picker.setMaxWidth(Double.MAX_VALUE);
            return picker;
        }
        TextField field = new TextField(last == null ? "" : last);
        field.setId("param-" + name);
        if (type == ParameterType.NUMBER) {
            field.setPromptText(tr("Zahl, z. B. 1234,5"));
        }
        return field;
    }

    /** Default reporting date: last day of the previous month (usual reporting date). */
    static LocalDate defaultReportingDate(LocalDate today) {
        return today.withDayOfMonth(1).minusDays(1);
    }

    private static java.util.Optional<LocalDate> parseDate(String text) {
        if (text == null || text.isBlank()) {
            return java.util.Optional.empty();
        }
        // stored as 31.10.2026 (older versions: 2026-10-31); suggested values also relative (endOfMonth(-1))
        try {
            return java.util.Optional.of((LocalDate) ParameterType.DATE.parse(text));
        } catch (IllegalArgumentException e) {
            return java.util.Optional.ofNullable(new GermanDateConverter().fromString(text));
        }
    }

    /**
     * Display name of a parameter in sentence case: "asOfDate" → "As of date", "fund_name" → "Fund name",
     * "fundId" → "Fund ID". Words written in capitals ("ISIN") stay as they are.
     */
    static String label(String name) {
        String spaced = name.replaceAll("([a-zäöü0-9])([A-ZÄÖÜ])", "$1 $2").replace('_', ' ').strip();
        if (spaced.isEmpty()) {
            return name;
        }
        StringBuilder sb = new StringBuilder();
        String[] words = spaced.split(" +");
        for (int i = 0; i < words.length; i++) {
            String word = words[i];
            boolean allCaps = word.length() > 1 && word.equals(word.toUpperCase(java.util.Locale.ROOT));
            if (word.equalsIgnoreCase("id")) {
                word = "ID";
            } else if (!allCaps) {
                word = word.toLowerCase(java.util.Locale.ROOT);
            }
            if (i == 0) {
                word = Character.toUpperCase(word.charAt(0)) + word.substring(1);
            }
            sb.append(i == 0 ? "" : " ").append(word);
        }
        return sb.toString();
    }

    /** Inputs as text, dates as DD.MM.YYYY (as on the command line). */
    private Map<String, String> values() {
        Map<String, String> values = new LinkedHashMap<>();
        inputs.forEach((name, node) -> {
            if (node instanceof DatePicker picker) {
                // also take an input that was typed but not yet confirmed
                LocalDate date = picker.getConverter().fromString(picker.getEditor().getText());
                values.put(name, date != null ? GERMAN_DATE.format(date) : "");
            } else if (node instanceof TextField field) {
                values.put(name, field.getText());
            }
        });
        return values;
    }

    // --- Run ----------------------------------------------------------------------------------

    private void start(PresentationEntry entry) {
        Map<String, String> values = values();
        values.forEach((name, value) -> {
            if (!value.isBlank()) {
                settings.setLastParameter(entry.id(), name, value.strip());
            }
        });
        RunRequest request;
        try {
            request = new RunRequest(workspace.loadPresentation(entry.id()), workspace.loadDataSources(), values,
                    workspace.outputDir());
        } catch (ConfigException e) {
            showProblems(tr("Konfiguration fehlerhaft"), e.problems());
            return;
        }
        if (seriesToggle.isVisible() && seriesToggle.isSelected()) {
            String parameter = request.presentation().config().series().parameter();
            Map<String, String> withoutSeries = new LinkedHashMap<>(values);
            withoutSeries.remove(parameter);
            startSeries(entry, new RunRequest(request.presentation(), request.dataSources(), withoutSeries,
                    request.outputDir()));
            return;
        }

        Cancellation control = startCancellable();
        Task<RunResult> task = new Task<>() {
            @Override
            protected RunResult call() throws Exception {
                return updater().run(request, new RunListener() {
                    @Override
                    public void bindingStarted(int index, int total, com.pptupdater.core.config.BindingConfig b) {
                        updateProgress(index, total);
                        updateMessage(tr("Binding %d von %d: %s", index + 1, total, b.shape()));
                    }
                }, control);
            }
        };
        progress.progressProperty().bind(task.progressProperty());
        progressText.textProperty().bind(task.messageProperty());
        status.bind(javafx.beans.binding.Bindings.concat(tr("Wird erzeugt …") + " ", task.messageProperty()));
        shown.set(null);
        progress.setVisible(true);
        runButton.setDisable(true);
        list.setDisable(true);
        resultBox.getChildren().clear();

        task.setOnSucceeded(e -> finish(() -> {
            RunResult result = task.getValue();
            showResult(result.report(), result.output(), result.reportFile());
            loadHistory(entry);
        }));
        task.setOnFailed(e -> finish(() -> {
            Throwable ex = task.getException();
            if (cancelled(ex)) {
                showCancelled(tr("Es wurde keine Präsentation geschrieben."));
            } else if (ex instanceof RunException run) {
                showProblems(tr("Lauf nicht möglich"), run.problems());
            } else {
                showProblems(tr("Interner Fehler"), List.of(String.valueOf(ex)));
            }
        }));
        executor.execute(task);
    }

    /** true while a run or series run of this page is running. */
    boolean isRunning() {
        return cancellation != null;
    }

    /** New cancellation state for a run; shows the "Cancel" button. */
    private Cancellation startCancellable() {
        cancellation = Cancellation.none();
        cancelButton.setDisable(false);
        showCancel(true);
        return cancellation;
    }

    private void cancelRun() {
        if (cancellation != null) {
            cancelButton.setDisable(true);
            cancellation.cancel();
        }
    }

    private void showCancel(boolean visible) {
        cancelButton.setVisible(visible);
        cancelButton.setManaged(visible);
    }

    private static boolean cancelled(Throwable ex) {
        return ex instanceof RunException run && run.isCancelled();
    }

    private void showCancelled(String detail) {
        shown.set(null);
        Label heading = new Label(tr("Lauf abgebrochen"), Icons.of(Feather.X_SQUARE));
        heading.getStyleClass().addAll(Styles.TITLE_4, Styles.WARNING);
        Label text = new Label(detail);
        text.getStyleClass().add(Styles.TEXT_MUTED);
        Ui.wrap(heading);
        Ui.wrap(text);
        VBox box = new VBox(6, heading, text);
        box.setId("runCancelled");
        resultBox.getChildren().setAll(box);
    }

    private void finish(Runnable then) {
        cancellation = null;
        showCancel(false);
        status.unbind();
        status.set(StatusBar.ready());
        progress.progressProperty().unbind();
        progressText.textProperty().unbind();
        progress.setVisible(false);
        progressText.setText("");
        runButton.setDisable(false);
        list.setDisable(false);
        then.run();
    }

    private void showProblems(String title, List<String> problems) {
        shown.set(null);
        resultBox.getChildren().setAll(problemsBox(title, problems));
    }

    /** Error bar with a button and context menu that copy the error text to the clipboard. */
    private VBox problemsBox(String title, List<String> problems) {
        Label heading = new Label(title, Icons.of(Feather.X_CIRCLE));
        heading.getStyleClass().addAll(Styles.TITLE_4, Styles.DANGER);
        String list = problems.stream().map(p -> "• " + p).collect(Collectors.joining("\n"));
        Label text = Ui.wrap(new Label(list));
        Ui.wrap(heading);
        Runnable copy = () -> copyProblems(title + "\n" + list);
        Button copyButton = new Button(tr("Fehlertext kopieren"), Icons.of(Feather.COPY));
        copyButton.setId("copyProblems");
        copyButton.getStyleClass().add(Styles.SMALL);
        copyButton.setTooltip(new Tooltip(tr("Überschrift und Meldungen in die Zwischenablage kopieren")));
        copyButton.setOnAction(e -> copy.run());
        javafx.scene.control.ContextMenu menu = new javafx.scene.control.ContextMenu(
                Ui.menuItem("menu-copyProblems", tr("Kopieren"), Feather.COPY, copy));
        text.setContextMenu(menu);
        heading.setContextMenu(menu);
        VBox box = new VBox(6, heading, text, copyButton);
        box.getStyleClass().addAll("result-banner", "banner-danger");
        box.setId("problems");
        return box;
    }

    private void copyProblems(String text) {
        javafx.scene.input.ClipboardContent content = new javafx.scene.input.ClipboardContent();
        content.putString(text);
        javafx.scene.input.Clipboard.getSystemClipboard().setContent(content);
        toasts.success(tr("Fehlertext in die Zwischenablage kopiert"));
    }

    private void showResult(RunReport report, Path output, Path reportFile) {
        resultBox.getChildren().setAll(resultNodes(report, output, reportFile));
    }

    /** Result of a run: status, buttons, report table and details. */
    private List<Node> resultNodes(RunReport report, Path output, Path reportFile) {
        Label heading = StatusLabels.of(report.status());
        heading.setText(switch (report.status()) {
            case OK -> tr("Präsentation erzeugt");
            case WARNING -> tr("Präsentation erzeugt – bitte Warnungen prüfen");
            case ERROR -> tr("Präsentation erzeugt – einzelne Shapes nicht befüllt");
            case SKIPPED -> tr("Präsentation erzeugt");
        });
        heading.getStyleClass().add(Styles.TITLE_4);
        heading.setId("resultStatus");
        Label counts = new Label(tr("%d OK · %d Warnung · %d Fehler · %d übersprungen · %s s",
                report.count(BindingStatus.OK), report.count(BindingStatus.WARNING),
                report.count(BindingStatus.ERROR), report.count(BindingStatus.SKIPPED),
                String.format("%.1f", report.durationMs() / 1000.0)));
        counts.getStyleClass().add(Styles.TEXT_MUTED);
        Label file = new Label(output.getFileName().toString(), Icons.of(Feather.FILE));
        file.setId("resultFile");
        file.setTooltip(new Tooltip(output.toString()));
        Label when = new Label(tr("Gestartet %s · Parameter: %s",
                START_TIME.format(report.startedAt().atZone(java.time.ZoneId.systemDefault())),
                report.parameters().entrySet().stream().map(p -> p.getKey() + " = " + p.getValue())
                        .collect(Collectors.joining(", ")))
                + (report.startedBy().isEmpty() ? "" : tr(" · von %s", report.startedBy())));
        when.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
        Label checks = new Label(report.checks().isEmpty() ? "" : tr("Prüfungen: %s", report.checks().stream()
                .map(k -> k.name() + " – " + StatusLabels.text(k.status()) + (k.status() == BindingStatus.OK ? ""
                        : " (" + String.join("; ", k.messages()) + ")"))
                .collect(Collectors.joining(" · "))));
        checks.setId("resultChecks");
        checks.getStyleClass().add(Styles.TEXT_SMALL);
        checks.setVisible(!report.checks().isEmpty());
        checks.setManaged(!report.checks().isEmpty());

        Button open = new Button(tr("Präsentation öffnen"), Icons.of(Feather.EXTERNAL_LINK));
        open.getStyleClass().add(Styles.ACCENT);
        open.setId("openResult");
        open.setOnAction(e -> opener.open(output));
        open.setDisable(!java.nio.file.Files.exists(output));
        Button folder = new Button(tr("Ordner"), Icons.of(Feather.FOLDER));
        folder.setTooltip(new Tooltip(tr("Ordner mit Präsentation und Protokoll öffnen")));
        folder.setOnAction(e -> opener.open(output.getParent()));
        Button export = new Button(tr("Excel-Protokoll"), Icons.of(Feather.DOWNLOAD));
        export.setTooltip(new Tooltip(tr("Protokoll als Excel-Datei exportieren")));
        export.setId("exportProtocol");
        export.setOnAction(e -> exportProtocol(report, reportFile));
        Button pdf = new Button("PDF", Icons.of(Feather.FILE_TEXT));
        pdf.setTooltip(new Tooltip(tr("Präsentation zusätzlich als PDF speichern und öffnen (braucht LibreOffice)")));
        pdf.setId("exportPdf");
        pdf.setDisable(!java.nio.file.Files.exists(output));
        pdf.setOnAction(e -> exportPdf(output, pdf));
        for (Button b : List.of(open, folder, export, pdf)) {
            b.setMinWidth(Region.USE_PREF_SIZE);
        }
        HBox buttons = new HBox(8, open, folder, export, pdf);
        exportInfo.setText("");
        exportInfo.setGraphic(null);
        exportInfo.setId("exportInfo");
        exportInfo.managedProperty().bind(exportInfo.textProperty().isEmpty().not());
        exportInfo.visibleProperty().bind(exportInfo.managedProperty());
        exportInfo.getStyleClass().add(Styles.TEXT_SMALL);

        Label messages = new Label(problemMessages(report.bindings()));
        messages.setId("resultMessages");
        messages.setVisible(!messages.getText().isEmpty());
        messages.setManaged(messages.isVisible());
        for (Label label : List.of(heading, counts, file, when, checks, messages, exportInfo)) {
            Ui.wrap(label);
        }

        VBox banner = new VBox(8, heading, counts, file, messages, when, checks, buttons, exportInfo);
        banner.getStyleClass().addAll("result-banner", "banner-" + StatusLabels.styleClass(report.status()));

        shown.set(new Shown(report, output, reportFile));
        table.setItems(FXCollections.observableArrayList(report.bindings()));
        table.getSelectionModel().clearSelection();
        bindingDetail.setText("");
        return List.of(banner, Ui.card(tr("Protokoll"), tr("Zeile auswählen, um alle Meldungen, Datenquelle"
                + " und Abfrage zu sehen."), table, bindingDetail));
    }

    /** At most this many shapes with a warning or error are shown directly in the message bar. */
    static final int MAX_BANNER_MESSAGES = 10;

    /**
     * Messages of all shapes with a warning or error for the message bar, one line per shape; empty if everything
     * is fine. Shapes beyond {@link #MAX_BANNER_MESSAGES} refer to the report.
     */
    static String problemMessages(List<BindingResult> bindings) {
        List<BindingResult> problems = bindings.stream()
                .filter(b -> b.status() == BindingStatus.WARNING || b.status() == BindingStatus.ERROR).toList();
        if (problems.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(tr("Meldungen:"));
        problems.stream().limit(MAX_BANNER_MESSAGES).forEach(b -> sb.append("\n• ").append(b.shape()).append(": ")
                .append(b.messages().isEmpty() ? StatusLabels.text(b.status()) : String.join(" · ", b.messages())));
        if (problems.size() > MAX_BANNER_MESSAGES) {
            sb.append("\n").append(tr("… und %d weitere – siehe Protokoll", problems.size() - MAX_BANNER_MESSAGES));
        }
        return sb.toString();
    }

    /** Ctrl+Enter: like a click on "Create presentation" or "Create series". */
    @Override
    public boolean run() {
        if (runButton.getScene() == null || runButton.isDisabled() || !runButton.isVisible()) {
            return false;
        }
        runButton.fire();
        return true;
    }

    // --- Series run (F20) ----------------------------------------------------------------------

    private PptUpdater updater() {
        return new PptUpdater(config -> new DataSources(config, Connectors.factory(passwords)),
                java.time.Clock.systemDefaultZone());
    }

    private void startSeries(PresentationEntry entry, RunRequest request) {
        String parameter = request.presentation().config().series().parameter();
        Cancellation control = startCancellable();
        Task<SeriesRunner.Result> task = new Task<>() {
            // only written and read in the thread of the run; volatile for visibility
            private volatile int value;
            private volatile int values = 1;
            private volatile String current = "";

            @Override
            protected SeriesRunner.Result call() throws Exception {
                return new SeriesRunner(updater(), config -> new DataSources(config,
                        Connectors.factory(passwords))).run(request, null, new SeriesListener() {
                            @Override
                            public void valueStarted(int index, int total, String v) {
                                value = index;
                                values = total;
                                current = v;
                                updateProgress(index, total);
                                updateMessage(tr("%s %s (%d von %d)", label(parameter), v, index + 1, total));
                            }

                            @Override
                            public void bindingStarted(int index, int total, BindingConfig b) {
                                updateProgress(value + (double) index / total, values);
                                updateMessage(tr("%s %s (%d von %d) · Binding %d von %d", label(parameter), current,
                                        value + 1, values, index + 1, total));
                            }
                        }, control);
            }
        };
        progress.progressProperty().bind(task.progressProperty());
        progressText.textProperty().bind(task.messageProperty());
        status.bind(javafx.beans.binding.Bindings.concat(tr("Wird erzeugt …") + " ", task.messageProperty()));
        shown.set(null);
        progress.setVisible(true);
        runButton.setDisable(true);
        list.setDisable(true);
        resultBox.getChildren().clear();
        task.setOnSucceeded(e -> finish(() -> {
            showSeriesResult(task.getValue());
            loadHistory(entry);
        }));
        task.setOnFailed(e -> finish(() -> {
            Throwable ex = task.getException();
            if (cancelled(ex)) {
                showCancelled(tr("Bereits erzeugte Präsentationen der Serie liegen im Ausgabeordner."));
                loadHistory(entry);
                return;
            }
            showProblems(ex instanceof RunException ? tr("Serienlauf nicht möglich") : tr("Interner Fehler"),
                    ex instanceof RunException run ? run.problems() : List.of(String.valueOf(ex)));
        }));
        executor.execute(task);
    }

    private void showSeriesResult(SeriesRunner.Result result) {
        Label heading = StatusLabels.of(result.status());
        heading.setText(tr("Serie erzeugt: %d Präsentation(en) je %s", result.items().size(), label(result.parameter())));
        heading.getStyleClass().add(Styles.TITLE_4);
        heading.setId("seriesStatus");
        Label counts = new Label(tr("%d OK · %d Warnung · %d Fehler", result.count(BindingStatus.OK),
                result.count(BindingStatus.WARNING), result.count(BindingStatus.ERROR)));
        counts.getStyleClass().add(Styles.TEXT_MUTED);
        Button folder = new Button(tr("Ordner öffnen"), Icons.of(Feather.FOLDER));
        folder.setOnAction(e -> opener.open(workspace.outputDir()));
        Ui.wrap(heading);
        Ui.wrap(counts);
        VBox banner = new VBox(8, heading, counts, folder);
        banner.getStyleClass().addAll("result-banner", "banner-" + StatusLabels.styleClass(result.status()));

        TableView<SeriesRunner.Item> items = new TableView<>(FXCollections.observableArrayList(result.items()));
        items.setId("seriesTable");
        items.getStyleClass().addAll(Styles.STRIPED, Tweaks.EDGE_TO_EDGE);
        items.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        items.setPrefHeight(Math.min(260, 48 + 42 * result.items().size()));
        TableColumn<SeriesRunner.Item, BindingStatus> status = new TableColumn<>(tr("Status"));
        status.setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(c.getValue().status()));
        status.setCellFactory(c -> new TableCell<>() {
            @Override
            protected void updateItem(BindingStatus item, boolean empty) {
                super.updateItem(item, empty);
                setGraphic(empty || item == null ? null : StatusLabels.of(item));
                setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            }
        });
        status.setMinWidth(138);
        status.setMaxWidth(150);
        TableColumn<SeriesRunner.Item, String> value = new TableColumn<>(label(result.parameter()));
        value.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().value()));
        value.setMinWidth(110);
        TableColumn<SeriesRunner.Item, String> file = new TableColumn<>(tr("Ergebnis"));
        file.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().result() != null
                ? c.getValue().result().output().getFileName().toString() : String.join("; ", c.getValue().problems())));
        items.getColumns().setAll(List.of(status, value, file));

        VBox selected = new VBox(16);
        selected.setId("seriesSelection");
        items.getSelectionModel().selectedItemProperty().addListener((obs, old, item) -> {
            if (item == null) {
                selected.getChildren().clear();
            } else if (item.result() == null) {
                selected.getChildren().setAll(problemsBox(tr("Lauf für %s nicht möglich", item.value()),
                        item.problems()));
            } else {
                selected.getChildren().setAll(resultNodes(item.result().report(), item.result().output(),
                        item.result().reportFile()));
            }
        });
        resultBox.getChildren().setAll(banner, Ui.card(tr("Läufe der Serie"), tr("Zeile auswählen, um Ergebnis und"
                + " Protokoll dieses Laufs zu sehen."), items), selected);
    }

    // --- History and export -------------------------------------------------------------------

    private void buildHistory() {
        history.setId("runHistory");
        history.setPrefHeight(170);
        history.setPlaceholder(Ui.emptyHint(Feather.CLOCK, tr("Noch keine Läufe.")));
        history.setCellFactory(v -> new ListCell<>() {
            {
                setPrefWidth(0);
            }

            @Override
            protected void updateItem(RunReports.Stored item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                    return;
                }
                RunReport r = item.report();
                Label line = new Label(START_TIME.format(r.startedAt().atZone(java.time.ZoneId.systemDefault()))
                        + "   " + Path.of(r.output()).getFileName());
                Label params = new Label(r.parameters().entrySet().stream().map(p -> p.getKey() + " = " + p.getValue())
                        .collect(Collectors.joining(", ")) + " · " + StatusLabels.text(r.status())
                        + (r.user() == null || r.user().isBlank() ? "" : " · " + r.user()));
                params.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
                HBox row = new HBox(10, StatusLabels.icon(r.status()), new VBox(2, line, params));
                row.setAlignment(Pos.CENTER_LEFT);
                setText(null);
                setGraphic(row);
            }
        });
        history.getSelectionModel().selectedItemProperty().addListener((obs, old, sel) -> {
            if (sel != null) {
                showResult(sel.report(), Path.of(sel.report().output()), sel.file());
            }
        });
    }

    private void loadHistory(PresentationEntry entry) {
        try {
            history.setItems(FXCollections.observableArrayList(
                    RunReports.list(workspace.outputDir(), entry.displayName())));
        } catch (IOException e) {
            history.setItems(FXCollections.observableArrayList());
        }
    }

    /** Password of the selected presentation if its output is protected (environment variable), otherwise {@code null}. */
    private String protectionPassword() {
        var entry = list.getSelectionModel().getSelectedItem();
        if (entry == null) {
            return null;
        }
        try {
            var protection = workspace.loadPresentation(entry.id()).config().protection();
            return protection == null || protection.passwordEnv() == null ? null
                    : System.getenv(protection.passwordEnv().strip());
        } catch (com.pptupdater.core.config.ConfigException e) {
            return null;
        }
    }

    /** Create a PDF next to the presentation (LibreOffice, in the background) and open it. */
    private void exportPdf(Path output, Button button) {
        setBusy(button, true);
        exportInfo.setGraphic(null);
        exportInfo.setText(tr("PDF wird erzeugt …"));
        String password = protectionPassword();
        Task<Path> task = new Task<>() {
            @Override
            protected Path call() throws Exception {
                return PdfConverter.locate().convert(output, password);
            }
        };
        task.setOnSucceeded(e -> {
            setBusy(button, false);
            exportInfo.setText("");
            toasts.success(tr("PDF gespeichert: %s", task.getValue().getFileName()));
            opener.open(task.getValue());
        });
        task.setOnFailed(e -> {
            setBusy(button, false);
            exportInfo.setText(tr("PDF nicht erzeugt: %s", task.getException().getMessage()));
            exportInfo.setGraphic(Icons.of(Feather.X_CIRCLE));
        });
        executor.execute(task);
    }

    /** Disables a button during PDF creation unless its disabled state is bound (ribbon). */
    private static void setBusy(Button button, boolean busy) {
        if (!button.disableProperty().isBound()) {
            button.setDisable(busy);
        }
    }

    private void exportProtocol(RunReport report, Path reportFile) {
        dialogs.chooseSaveFile(tr("Protokoll exportieren"), ExcelReportExporter.defaultTarget(reportFile),
                tr("Excel-Arbeitsmappe"), "*.xlsx").ifPresent(target -> {
                    Path file = target.getFileName().toString().toLowerCase().endsWith(".xlsx") ? target
                            : target.resolveSibling(target.getFileName() + ".xlsx");
                    try {
                        new ExcelReportExporter().export(report, file);
                        exportInfo.setText("");
                        toasts.success(tr("Excel-Protokoll gespeichert: %s", file.getFileName()));
                        opener.open(file);
                    } catch (IOException e) {
                        exportInfo.setText(tr("Export fehlgeschlagen: %s", e.getMessage()));
                        exportInfo.setGraphic(Icons.of(Feather.X_CIRCLE));
                    }
                });
    }

    // --- Report table -------------------------------------------------------------------------

    private void buildTable() {
        table.setId("protocolTable");
        table.addEventHandler(javafx.scene.input.KeyEvent.KEY_PRESSED, e -> {
            if (new javafx.scene.input.KeyCodeCombination(javafx.scene.input.KeyCode.C,
                    javafx.scene.input.KeyCombination.SHORTCUT_DOWN).match(e)) {
                copySelectedBinding();
                e.consume();
            }
        });
        table.getStyleClass().addAll(Styles.STRIPED, Tweaks.EDGE_TO_EDGE);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPrefHeight(320);

        TableColumn<BindingResult, BindingStatus> status = new TableColumn<>(tr("Status"));
        status.setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(c.getValue().status()));
        status.setCellFactory(c -> new TableCell<>() {
            @Override
            protected void updateItem(BindingStatus item, boolean empty) {
                super.updateItem(item, empty);
                setGraphic(empty || item == null ? null : StatusLabels.of(item));
                setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            }
        });
        status.setMinWidth(138);
        status.setMaxWidth(150);

        TableColumn<BindingResult, String> shape = column(tr("Shape"), r -> r.shape(), 160);
        TableColumn<BindingResult, String> slides = column(tr("Folie"), r -> r.slides().stream().map(String::valueOf)
                .collect(Collectors.joining(", ")), 60);
        TableColumn<BindingResult, String> rows = column(tr("Zeilen"), r -> r.rows() == null ? "–" : r.rows().toString(),
                68);
        shape.setMinWidth(165);
        TableColumn<BindingResult, String> messages = column(tr("Meldungen"),
                r -> String.join("\n", r.messages()), 320);
        messages.setMinWidth(160);
        messages.setCellFactory(c -> new TableCell<>() {
            private final Label text = Ui.wrap(new Label());

            {
                setGraphic(text);
                setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            }

            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                text.setText(empty ? null : item);
                text.maxWidthProperty().bind(widthProperty().subtract(12));
            }
        });
        table.getColumns().setAll(List.of(status, shape, slides, rows, messages));

        bindingDetail.setId("bindingDetail");
        bindingDetail.setEditable(false);
        bindingDetail.setWrapText(true);
        bindingDetail.setPrefRowCount(6);
        bindingDetail.getStyleClass().add("monospace");
        table.getSelectionModel().selectedItemProperty().addListener((obs, old, r) -> bindingDetail.setText(
                r == null ? "" : describe(r)));
    }

    private static TableColumn<BindingResult, String> column(String title,
                                                             java.util.function.Function<BindingResult, String> value,
                                                             double width) {
        TableColumn<BindingResult, String> column = new TableColumn<>(title);
        column.setCellValueFactory(c -> new SimpleStringProperty(value.apply(c.getValue())));
        column.setPrefWidth(width);
        column.setMinWidth(width);
        return column;
    }

    /** Full details of a report entry: messages, data source and query. */
    static String describe(BindingResult r) {
        String type = switch (r.type()) {
            case TEXT -> tr("Text");
            case TABLE -> tr("Tabelle");
            case CHART -> tr("Chart");
            case SLIDE -> tr("Folie");
            case IMAGE -> tr("Bild");
            case SHAPE -> tr("Form");
        };
        StringBuilder sb = new StringBuilder(r.shape()).append(" (").append(type).append(") – ")
                .append(StatusLabels.text(r.status())).append('\n');
        r.messages().forEach(m -> sb.append("• ").append(m).append('\n'));
        if (!r.origins().isEmpty()) {
            sb.append(tr("Herkunft der Werte:")).append('\n');
            r.origins().forEach(o -> sb.append("  ").append(o.placeholder()).append(" = ").append(o.value())
                    .append("  ← ").append(o.origin()).append('\n'));
        }
        if (r.source() == null) {
            sb.append(tr("Keine Abfrage (nur Laufparameter oder manuell gepflegt)."));
        } else {
            sb.append(tr("Datenquelle: %s", r.source()));
            if (r.dataSha256() != null) {
                sb.append(" · ").append(tr("Prüfsumme der Daten: %s…", r.dataSha256().substring(0, 12)));
            }
            sb.append('\n').append(r.query());
        }
        return sb.toString();
    }

    // --- Helpers ------------------------------------------------------------------------------

    private static Label message(String text, String style) {
        Label label = new Label(text);
        label.setWrapText(true);
        label.getStyleClass().add(style);
        return label;
    }

    /** List: name, below it the template or an error note. */
    private static final class PresentationCell extends ListCell<PresentationEntry> {

        PresentationCell() {
            // bind the width to the list: long names are shortened instead of scrolling horizontally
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
            Label name = new Label(item.displayName());
            Label sub = new Label(item.isValid() ? item.presentation().templatePath().getFileName().toString()
                    : tr("Konfiguration fehlerhaft"));
            sub.getStyleClass().addAll(Styles.TEXT_SMALL, item.isValid() ? Styles.TEXT_MUTED : Styles.DANGER);
            VBox box = new VBox(2, name, sub);
            HBox row = new HBox(10, Icons.of(item.isValid() ? Feather.FILE_TEXT : Feather.ALERT_CIRCLE), box);
            row.setAlignment(Pos.CENTER_LEFT);
            setText(null);
            setGraphic(row);
        }
    }

    /** Date display and input as DD.MM.YYYY; also accepts 2026-10-31. */
    static final class GermanDateConverter extends StringConverter<LocalDate> {
        @Override
        public String toString(LocalDate date) {
            return date == null ? "" : GERMAN_DATE.format(date);
        }

        @Override
        public LocalDate fromString(String text) {
            if (text == null || text.isBlank()) {
                return null;
            }
            try {
                return (LocalDate) ParameterType.DATE.parse(text);
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
    }
}
