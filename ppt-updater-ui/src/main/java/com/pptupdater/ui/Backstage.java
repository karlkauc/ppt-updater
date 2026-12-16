package com.pptupdater.ui;

import com.pptupdater.core.i18n.I18n;
import static com.pptupdater.core.i18n.I18n.tr;

import atlantafx.base.theme.Styles;
import com.pptupdater.core.PptUpdater;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.feather.Feather;

/**
 * Backstage-Ansicht wie „Datei“ in Office: links eine Spalte in Akzentfarbe, rechts Start (Arbeitsverzeichnis
 * öffnen, Demo, zuletzt verwendet), Öffnen, Info und Optionen. Ohne Arbeitsverzeichnis ist sie der
 * Startbildschirm; sonst liegt sie über dem Hauptfenster und schließt mit ← oder Esc.
 */
final class Backstage extends BorderPane {

    /** Bereiche der linken Spalte. */
    enum Section { HOME, OPEN, INFO, OPTIONS }

    /** Was die Backstage-Ansicht auslösen kann. {@code close} und {@code closeWorkspace} sind ohne
     *  Arbeitsverzeichnis {@code null}; {@code language} schaltet die Sprache sofort um. */
    record Actions(Consumer<Path> openWorkspace, Consumer<Path> createDemo, Runnable closeWorkspace, Runnable close,
                   FileOpener opener, Consumer<I18n.Language> language) {
    }

    private final Map<Section, ToggleButton> nav = new EnumMap<>(Section.class);
    private final ToggleGroup group = new ToggleGroup();
    private final Path workspace;
    private final List<Path> recent;
    private final Actions actions;
    private final ThemeManager theme;
    private final BooleanProperty ribbonCollapsed;
    private Section current = Section.HOME;

    Backstage(Path workspace, List<Path> recent, Actions actions, ThemeManager theme,
              BooleanProperty ribbonCollapsed, Section section) {
        this.workspace = workspace;
        this.recent = recent.stream().filter(Files::isDirectory).toList();
        this.actions = actions;
        this.theme = theme;
        this.ribbonCollapsed = ribbonCollapsed;
        getStyleClass().add("backstage");
        setId("backstage");

        VBox left = new VBox(2);
        left.getStyleClass().add("backstage-nav");
        if (actions.close() != null) {
            Button back = new Button(null, Icons.of(Feather.ARROW_LEFT));
            back.setId("backstageBack");
            back.getStyleClass().setAll("button", "backstage-back");
            back.setTooltip(new Tooltip(tr("Zurück (Esc)")));
            back.setOnAction(e -> actions.close().run());
            left.getChildren().add(back);
        } else {
            HBox brand = new HBox(8, Branding.logo(22), new Label("PPT Updater"));
            brand.getStyleClass().add("backstage-brand");
            brand.setAlignment(Pos.CENTER_LEFT);
            left.getChildren().add(brand);
        }
        left.getChildren().addAll(navButton(Section.HOME, tr("Start"), Feather.HOME),
                navButton(Section.OPEN, tr("Öffnen"), Feather.FOLDER));
        if (actions.closeWorkspace() != null) {
            Button close = new Button(tr("Schließen"), Icons.of(Feather.X_SQUARE));
            close.setId("changeWorkspace");
            close.getStyleClass().setAll("button", "backstage-item");
            close.setMaxWidth(Double.MAX_VALUE);
            close.setTooltip(new Tooltip(tr("Arbeitsverzeichnis schließen und zum Startbildschirm")));
            close.setOnAction(e -> actions.closeWorkspace().run());
            left.getChildren().add(close);
        }
        Region spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);
        left.getChildren().add(spacer);
        if (actions.close() == null) {
            // Startbildschirm hat keine Statusleiste: Sprache hier direkt umschaltbar
            left.getChildren().add(welcomeLanguages());
        }
        left.getChildren().addAll(navButton(Section.INFO, tr("Info"), Feather.INFO),
                navButton(Section.OPTIONS, tr("Optionen"), Feather.SETTINGS));
        setLeft(left);

        addEventHandler(KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.ESCAPE && actions.close() != null) {
                e.consume();
                actions.close().run();
            }
        });
        show(section);
    }

    /** „Deutsch | English“ unten in der linken Spalte des Startbildschirms. */
    private HBox welcomeLanguages() {
        HBox box = new HBox(2, Icons.of(Feather.GLOBE));
        box.setId("welcomeLanguages");
        box.getStyleClass().add("backstage-languages");
        box.setAlignment(Pos.CENTER_LEFT);
        for (I18n.Language language : List.of(I18n.Language.GERMAN, I18n.Language.ENGLISH)) {
            Button button = new Button(language == I18n.Language.GERMAN ? "Deutsch" : "English");
            button.setId(language == I18n.Language.GERMAN ? "welcome-lang-de" : "welcome-lang-en");
            button.getStyleClass().setAll("button", "backstage-language");
            if (I18n.current() == language) {
                button.getStyleClass().add("selected");
            }
            button.setOnAction(e -> actions.language().accept(language));
            box.getChildren().add(button);
        }
        return box;
    }

    /** Angezeigter Bereich. */
    Section section() {
        return current;
    }

    private ToggleButton navButton(Section section, String text, Ikon icon) {
        ToggleButton button = new ToggleButton(text, Icons.of(icon));
        button.setId("bs-" + section.name().toLowerCase());
        button.getStyleClass().setAll("backstage-item");
        button.setToggleGroup(group);
        button.setMaxWidth(Double.MAX_VALUE);
        button.setOnAction(e -> show(section));
        nav.put(section, button);
        return button;
    }

    void show(Section section) {
        current = section;
        nav.get(section).setSelected(true);
        VBox content = switch (section) {
            case HOME -> home();
            case OPEN -> open();
            case INFO -> info();
            case OPTIONS -> options();
        };
        content.getStyleClass().add("backstage-content");
        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().addAll("backstage-scroll", atlantafx.base.theme.Tweaks.EDGE_TO_EDGE);
        setCenter(scroll);
    }

    // --- Start --------------------------------------------------------------------------------

    private VBox home() {
        Button open = tile("openWorkspace", Feather.FOLDER, tr("Arbeitsverzeichnis öffnen"),
                tr("Einen vorhandenen Ordner mit Präsentationen und Datenquellen öffnen oder einen leeren Ordner neu"
                        + " einrichten."));
        open.setOnAction(e -> browse(tr("Arbeitsverzeichnis wählen"), actions.openWorkspace()));
        Button demo = tile("createDemo", Feather.PLAY_CIRCLE, tr("Demo ausprobieren"),
                tr("Legt in einem leeren Ordner eine Beispielpräsentation mit Beispieldatenbank an, die sofort"
                        + " läuft."));
        demo.setOnAction(e -> browse(tr("Leeren Ordner für die Demo wählen"), actions.createDemo()));
        HBox tiles = new HBox(16, open, demo);

        Label intro = new Label(tr("Präsentationen, Vorlagen und Datenquellen liegen in einem Arbeitsverzeichnis. "
                + "Es kann auf einem Netzlaufwerk liegen und von mehreren Personen genutzt werden."));
        intro.setWrapText(true);
        intro.getStyleClass().add(Styles.TEXT_MUTED);
        VBox box = new VBox(14, heading(greeting()), intro, sectionTitle(tr("Neu")), tiles);
        if (!recent.isEmpty()) {
            box.getChildren().addAll(sectionTitle(tr("Zuletzt verwendet")), recentList("recentWorkspaces"));
        }
        return box;
    }

    /** Begrüßung je nach Tageszeit, wie in Office. */
    static String greeting() {
        int hour = java.time.LocalTime.now().getHour();
        return hour < 11 ? tr("Guten Morgen") : hour < 18 ? tr("Guten Tag") : tr("Guten Abend");
    }

    private static Button tile(String id, Ikon icon, String title, String description) {
        Label head = new Label(title);
        head.getStyleClass().add("title");
        Label body = new Label(description);
        body.setWrapText(true);
        body.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
        body.setMaxWidth(240);
        VBox text = new VBox(6, Icons.of(icon), head, body);
        Button button = new Button(null, text);
        button.setId(id);
        button.getStyleClass().setAll("welcome-card");
        button.setPrefSize(280, 140);
        button.setMaxWidth(280);
        return button;
    }

    // --- Öffnen -------------------------------------------------------------------------------

    private VBox open() {
        Button browse = new Button(tr("Durchsuchen"), Icons.of(Feather.FOLDER));
        browse.setId("browseWorkspace");
        browse.getStyleClass().add("backstage-command");
        browse.setOnAction(e -> browse(tr("Arbeitsverzeichnis wählen"), actions.openWorkspace()));
        VBox box = new VBox(14, heading(tr("Öffnen")), browse,
                sectionTitle(tr("Zuletzt verwendete Arbeitsverzeichnisse")));
        box.getChildren().add(recent.isEmpty() ? muted(tr("Noch keine.")) : recentList("openRecent"));
        return box;
    }

    /** Liste wie „Zuletzt verwendet“ in Office: Ordnersymbol, Name, darunter der Pfad. */
    private VBox recentList(String id) {
        VBox list = new VBox(0);
        list.setId(id);
        list.getStyleClass().add("recent-list");
        for (Path dir : recent) {
            Label name = new Label(dir.getFileName() != null ? dir.getFileName().toString() : dir.toString());
            name.getStyleClass().add("recent-name");
            Label path = new Label(dir.toString());
            path.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
            HBox row = new HBox(12, Icons.of(Feather.FOLDER, 20), new VBox(1, name, path));
            row.setAlignment(Pos.CENTER_LEFT);
            if (dir.equals(workspace)) {
                Label current = new Label(tr("geöffnet"));
                current.getStyleClass().addAll(Styles.TEXT_SMALL, "recent-current");
                row.getChildren().add(current);
            }
            Hyperlink link = new Hyperlink(null, row);
            link.getStyleClass().add("recent-item");
            link.setMaxWidth(Double.MAX_VALUE);
            link.setTooltip(new Tooltip(dir.toString()));
            link.setOnAction(e -> actions.openWorkspace().accept(dir));
            list.getChildren().add(link);
        }
        return list;
    }

    private void browse(String title, Consumer<Path> action) {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle(title);
        if (workspace != null && workspace.getParent() != null && Files.isDirectory(workspace.getParent())) {
            chooser.setInitialDirectory(workspace.getParent().toFile());
        }
        var dir = chooser.showDialog(getScene().getWindow());
        if (dir != null) {
            action.accept(dir.toPath());
        }
    }

    // --- Info ---------------------------------------------------------------------------------

    private VBox info() {
        Label name = new Label("PPT Updater");
        name.getStyleClass().add(Styles.TITLE_3);
        Label tagline = new Label(tr("PowerPoint-Präsentationen aus Datenbanken aktualisieren"));
        tagline.getStyleClass().add(Styles.TEXT_MUTED);
        HBox head = new HBox(16, Branding.logo(64), new VBox(4, name, tagline));
        head.setAlignment(Pos.CENTER_LEFT);

        Path log = Launcher.logFile();
        GridPane facts = new GridPane();
        facts.setId("infoFacts");
        facts.setHgap(18);
        facts.setVgap(6);
        int row = 0;
        row = fact(facts, row, tr("Version"), PptUpdater.VERSION);
        row = fact(facts, row, tr("Lizenz"), tr("Apache License 2.0 (Open Source)"));
        row = fact(facts, row, "Java", System.getProperty("java.version") + " (" + System.getProperty("java.vendor")
                + ")");
        row = fact(facts, row, tr("System"), System.getProperty("os.name") + " " + System.getProperty("os.version"));
        row = fact(facts, row, tr("Arbeitsverzeichnis"), workspace == null ? "–" : workspace.toString());
        fact(facts, row, tr("Log-Datei"), log.toString());

        Button openLog = command("openLogFolder", tr("Log-Ordner öffnen"), Feather.FILE_TEXT,
                () -> actions.opener().open(log.getParent()));
        Optional<Path> docs = Help.documentation();
        Button help = command("openHelp", tr("Hilfe öffnen"), Feather.HELP_CIRCLE, () -> docs.ifPresent(
                actions.opener()::open));
        help.setDisable(docs.isEmpty());
        HBox buttons = new HBox(8, openLog, help);
        if (workspace != null) {
            buttons.getChildren().add(command("openWorkspaceFolder", tr("Arbeitsverzeichnis im Explorer"),
                    Feather.FOLDER, () -> actions.opener().open(workspace)));
        }
        VBox box = new VBox(18, heading(tr("Info")), head, facts, buttons);
        box.getChildren().addAll(thirdPartyLicenses());
        return box;
    }

    /** Drittlizenzen: Tabelle der mitgelieferten Bibliotheken (aus der Stückliste erzeugt). */
    private static List<Node> thirdPartyLicenses() {
        List<ThirdPartyLicenses.Entry> entries = ThirdPartyLicenses.load();
        if (entries.isEmpty()) {
            return List.of();
        }
        TableView<ThirdPartyLicenses.Entry> table = new TableView<>(FXCollections.observableArrayList(entries));
        table.setId("thirdPartyLicenses");
        table.getColumns().add(column(tr("Bibliothek"), 380, ThirdPartyLicenses.Entry::name));
        table.getColumns().add(column(tr("Version"), 100, ThirdPartyLicenses.Entry::version));
        table.getColumns().add(column(tr("Lizenz"), 240, e -> String.join(", ", e.licenses())));
        table.getColumns().add(column(tr("Webseite"), 260, ThirdPartyLicenses.Entry::url));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPrefHeight(240);
        table.setMaxWidth(980);
        Label note = muted(tr("PPT Updater enthält %d Bibliotheken anderer Hersteller unter den genannten Lizenzen."
                + " Die Liste und die Stückliste (SBOM) liegen auch im Ordner „licenses“ des Programmverzeichnisses.", entries.size()));
        note.setWrapText(true);
        return List.of(sectionTitle(tr("Drittlizenzen")), note, table);
    }

    private static TableColumn<ThirdPartyLicenses.Entry, String> column(
            String title, double width, java.util.function.Function<ThirdPartyLicenses.Entry, String> value) {
        TableColumn<ThirdPartyLicenses.Entry, String> column = new TableColumn<>(title);
        column.setPrefWidth(width);
        column.setCellValueFactory(c -> new ReadOnlyStringWrapper(value.apply(c.getValue())));
        return column;
    }

    private static int fact(GridPane grid, int row, String label, String value) {
        Label l = new Label(label);
        l.getStyleClass().add(Styles.TEXT_MUTED);
        Label v = new Label(value);
        v.setWrapText(true);
        v.setMaxWidth(520);
        grid.addRow(row, l, v);
        return row + 1;
    }

    // --- Optionen -----------------------------------------------------------------------------

    private VBox options() {
        ToggleGroup themes = new ToggleGroup();
        VBox themeBox = new VBox(8);
        for (ThemeManager.Mode mode : ThemeManager.Mode.values()) {
            RadioButton radio = new RadioButton(mode == ThemeManager.Mode.SYSTEM ? tr("Systemeinstellung verwenden")
                    : mode.label());
            radio.setId("theme-" + mode.name().toLowerCase());
            radio.setToggleGroup(themes);
            radio.setSelected(theme.modeProperty().get() == mode);
            radio.setOnAction(e -> theme.modeProperty().set(mode));
            themeBox.getChildren().add(radio);
        }
        Label themeHint = muted(tr("„Systemeinstellung verwenden“ folgt dem Windows-App-Modus (hell oder dunkel). Die "
                + "Folienvorschau bleibt immer hell wie in PowerPoint."));

        ToggleGroup languages = new ToggleGroup();
        VBox languageBox = new VBox(8);
        I18n.Language savedLanguage = theme.settings().language();
        for (I18n.Language language : I18n.Language.values()) {
            RadioButton radio = new RadioButton(StatusBar.label(language));
            radio.setId("language-" + language.name().toLowerCase(java.util.Locale.ROOT));
            radio.setToggleGroup(languages);
            radio.setSelected(savedLanguage == language);
            radio.setOnAction(e -> actions.language().accept(language));
            languageBox.getChildren().add(radio);
        }

        CheckBox collapsed = new CheckBox(tr("Menüband reduziert anzeigen (nur Registerkarten)"));
        collapsed.setId("optionRibbonCollapsed");
        collapsed.selectedProperty().bindBidirectional(ribbonCollapsed);

        return new VBox(14, heading(tr("Optionen")), sectionTitle(tr("Office-Design")), themeBox, themeHint,
                sectionTitle(tr("Menüband")), collapsed, muted(tr("Umschalten auch mit Strg+F1 oder Doppelklick auf "
                        + "eine Registerkarte.")), sectionTitle("Sprache / Language"), languageBox,
                muted(tr("Wirkt sofort. Auch über die Sprachwahl in der Statusleiste umschaltbar.")));
    }

    // --- Bausteine ----------------------------------------------------------------------------

    private static Label heading(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("backstage-heading");
        return label;
    }

    private static Label sectionTitle(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("backstage-section");
        VBox.setMargin(label, new Insets(8, 0, 0, 0));
        return label;
    }

    private static Label muted(String text) {
        Label label = new Label(text);
        label.setWrapText(true);
        label.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
        return label;
    }

    private static Button command(String id, String text, Ikon icon, Runnable action) {
        Button button = new Button(text, Icons.of(icon));
        button.setId(id);
        button.setOnAction(e -> action.run());
        return button;
    }

    /** Gewählter Bereich (für Tests). */
    Section selected() {
        return nav.entrySet().stream().filter(e -> e.getValue().isSelected()).map(Map.Entry::getKey).findFirst()
                .orElse(Section.HOME);
    }

    /** Erstes Element, das den Fokus bekommt (Esc funktioniert dann sofort). */
    Node focusTarget() {
        return nav.get(selected());
    }
}
