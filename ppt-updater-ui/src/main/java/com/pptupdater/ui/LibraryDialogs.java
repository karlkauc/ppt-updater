package com.pptupdater.ui;

import static com.pptupdater.core.i18n.I18n.tr;

import atlantafx.base.theme.Styles;
import com.pptupdater.core.config.ParameterType;
import com.pptupdater.core.library.LibrariesConfig;
import com.pptupdater.core.library.LibraryConfig;
import com.pptupdater.core.library.LibraryParameter;
import com.pptupdater.core.library.LibraryQuery;
import com.pptupdater.core.library.LocalizedText;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Predicate;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.transformation.FilteredList;
import javafx.event.ActionEvent;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Window;
import javafx.util.StringConverter;
import org.kordamp.ikonli.feather.Feather;

/** Dialoge zur Abfrage-Bibliothek: Abfrage auswählen und Abfrage in die Bibliothek übernehmen. */
final class LibraryDialogs {

    private LibraryDialogs() {
    }

    /** Suchtext einer Abfrage: Referenz, Titel und Beschreibung in beiden Sprachen, Schlagworte. */
    static String searchText(LibraryQuery q) {
        return String.join("\n", q.ref(), q.title().de(), q.title().en(), q.description().de(),
                q.description().en(), String.join(" ", q.tags()), q.source() == null ? "" : q.source())
                .toLowerCase(Locale.ROOT);
    }

    /** Alle Wörter müssen vorkommen (Groß-/Kleinschreibung egal). */
    static Predicate<LibraryQuery> filter(String text) {
        String t = text == null ? "" : text.strip().toLowerCase(Locale.ROOT);
        if (t.isEmpty()) {
            return q -> true;
        }
        List<String> words = List.of(t.split("\\s+"));
        return q -> {
            String haystack = searchText(q);
            return words.stream().allMatch(haystack::contains);
        };
    }

    /** Listenzeile: Titel, Referenz mit Datenquelle und Parametern, Beschreibung. */
    static final class QueryCell extends ListCell<LibraryQuery> {
        @Override
        protected void updateItem(LibraryQuery q, boolean empty) {
            super.updateItem(q, empty);
            if (empty || q == null) {
                setGraphic(null);
                setText(null);
                return;
            }
            Label title = new Label(q.title().current());
            title.getStyleClass().add(Styles.TEXT_BOLD);
            List<String> meta = new ArrayList<>();
            meta.add(q.ref());
            if (q.source() != null) {
                meta.add(q.source());
            }
            if (!q.parameters().isEmpty()) {
                meta.add(String.join(", ", q.parameters().stream().map(p -> ":" + p.name()).toList()));
            }
            Label ref = new Label(String.join(" · ", meta));
            ref.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
            VBox box = new VBox(2, title, ref);
            if (!q.description().isEmpty()) {
                Label desc = new Label(q.description().current());
                desc.setWrapText(true);
                desc.setMinHeight(Region.USE_PREF_SIZE);
                if (getListView() != null) {
                    desc.prefWidthProperty().bind(getListView().widthProperty().subtract(40));
                    desc.maxWidthProperty().bind(desc.prefWidthProperty());
                }
                desc.getStyleClass().add(Styles.TEXT_SMALL);
                box.getChildren().add(desc);
            }
            setText(null);
            setGraphic(box);
        }
    }

    /** Abfrage aus der Bibliothek wählen; vorausgewählt ist {@code current}. */
    static Optional<LibraryQuery> pick(Window owner, List<LibraryQuery> queries, LibraryQuery current) {
        return pickDialog(owner, queries, current).showAndWait();
    }

    /** Dialog zu {@link #pick} (ohne ihn anzuzeigen; Screenshots). */
    static Dialog<LibraryQuery> pickDialog(Window owner, List<LibraryQuery> queries, LibraryQuery current) {
        Dialog<LibraryQuery> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle(tr("Abfrage-Bibliothek"));
        dialog.setHeaderText(tr("Abfrage aus der Bibliothek wählen"));
        TextField search = new TextField();
        search.setId("libraryPickerSearch");
        search.setPromptText(tr("Suchen: ID, Titel, Beschreibung, Schlagwort"));
        FilteredList<LibraryQuery> visible = new FilteredList<>(FXCollections.observableArrayList(queries));
        ListView<LibraryQuery> list = new ListView<>(visible);
        list.setId("libraryPickerList");
        list.setCellFactory(l -> new QueryCell());
        list.setPrefSize(640, 440);
        list.setPlaceholder(new Label(queries.isEmpty()
                ? tr("Die Bibliothek enthält noch keine Abfragen.") : tr("Keine Abfrage passt zur Suche.")));
        search.textProperty().addListener((o, a, v) -> {
            visible.setPredicate(filter(v));
            if (list.getSelectionModel().isEmpty() && !visible.isEmpty()) {
                list.getSelectionModel().selectFirst();
            }
        });
        if (current != null) {
            list.getSelectionModel().select(current);
            list.scrollTo(current);
        } else if (!queries.isEmpty()) {
            list.getSelectionModel().selectFirst();
        }
        ButtonType ok = new ButtonType(tr("Verwenden"), ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().setAll(ok,
                new ButtonType(tr("Abbrechen"), ButtonBar.ButtonData.CANCEL_CLOSE));
        dialog.getDialogPane().lookupButton(ok).disableProperty()
                .bind(list.getSelectionModel().selectedItemProperty().isNull());
        list.setOnMouseClicked(e -> {
            if (e.getButton() == MouseButton.PRIMARY && e.getClickCount() == 2
                    && list.getSelectionModel().getSelectedItem() != null) {
                ((Button) dialog.getDialogPane().lookupButton(ok)).fire();
            }
        });
        VBox content = new VBox(8, search, list);
        VBox.setVgrow(list, Priority.ALWAYS);
        dialog.getDialogPane().setContent(content);
        dialog.setResizable(true);
        dialog.setResultConverter(b -> b == ok ? list.getSelectionModel().getSelectedItem() : null);
        Platform.runLater(search::requestFocus);
        return dialog;
    }

    /** „In Bibliothek übernehmen“: Titel, Beschreibung und Parameter ergänzen; leer, wenn abgebrochen. */
    static Optional<LibraryQuery> adopt(Window owner, LibraryAdoption adoption) {
        return adoptDialog(owner, adoption).showAndWait();
    }

    /** Dialog zu {@link #adopt} (ohne ihn anzuzeigen; Screenshots). */
    static Dialog<LibraryQuery> adoptDialog(Window owner, LibraryAdoption adoption) {
        LibraryQuery draft = adoption.draft();
        Dialog<LibraryQuery> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle(tr("Abfrage-Bibliothek"));
        dialog.setHeaderText(tr("Abfrage in die Bibliothek übernehmen"));

        ComboBox<String> library = new ComboBox<>(FXCollections.observableArrayList(adoption.libraries()));
        library.setId("adoptLibrary");
        library.setValue(draft.library());
        TextField id = new TextField(draft.id());
        id.setId("adoptId");
        id.setPromptText(tr("z. B. fonds/stammdaten"));
        TextField titleDe = new TextField(draft.title().de());
        titleDe.setId("adoptTitleDe");
        TextField titleEn = new TextField(draft.title().en());
        titleEn.setId("adoptTitleEn");
        TextArea descDe = area(draft.description().de(), "adoptDescDe");
        TextArea descEn = area(draft.description().en(), "adoptDescEn");
        TextField tags = new TextField(String.join(", ", draft.tags()));
        tags.setId("adoptTags");
        tags.setPromptText(tr("Schlagworte, durch Komma getrennt"));

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(8);
        int row = 0;
        grid.addRow(row++, label(tr("Bibliothek")), library);
        grid.addRow(row++, label(tr("ID")), id);
        grid.addRow(row++, label(tr("Titel (Deutsch)")), titleDe);
        grid.addRow(row++, label(tr("Titel (Englisch)")), titleEn);
        grid.addRow(row++, label(tr("Beschreibung (Deutsch)")), descDe);
        grid.addRow(row++, label(tr("Beschreibung (Englisch)")), descEn);
        grid.addRow(row++, label(tr("Schlagworte")), tags);
        GridPane.setHgrow(id, Priority.ALWAYS);

        List<ComboBox<ParameterType>> types = new ArrayList<>();
        List<TextField[]> descriptions = new ArrayList<>();
        GridPane params = new GridPane();
        params.setId("adoptParameters");
        params.setHgap(10);
        params.setVgap(6);
        if (!draft.parameters().isEmpty()) {
            params.addRow(0, header(tr("Parameter")), header(tr("Typ")), header(tr("Beschreibung (Deutsch)")),
                    header(tr("Beschreibung (Englisch)")));
            int r = 1;
            for (LibraryParameter p : draft.parameters()) {
                ComboBox<ParameterType> type = new ComboBox<>(FXCollections.observableArrayList(ParameterType.values()));
                type.setId("adoptType-" + p.name());
                type.setConverter(typeConverter());
                type.setValue(p.type());
                TextField de = new TextField(p.description().de());
                de.setId("adoptParamDe-" + p.name());
                TextField en = new TextField(p.description().en());
                en.setId("adoptParamEn-" + p.name());
                types.add(type);
                descriptions.add(new TextField[] {de, en});
                params.addRow(r++, new Label(":" + p.name()), type, de, en);
            }
        }
        Label source = new Label(draft.source() == null
                ? tr("Ohne Datenquelle: Bindings müssen eine angeben.")
                : tr("Datenquelle: %s (Bindings können eine andere angeben)", draft.source()));
        source.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
        Label problems = new Label();
        problems.setId("adoptProblems");
        problems.setWrapText(true);
        problems.getStyleClass().add(Styles.DANGER);
        problems.setManaged(false);
        problems.setVisible(false);
        VBox content = new VBox(12, grid, params, source, problems);
        content.setPrefWidth(720);
        dialog.getDialogPane().setContent(content);

        java.util.function.Supplier<LibraryQuery> result = () -> {
            List<LibraryParameter> parameters = new ArrayList<>();
            for (int i = 0; i < draft.parameters().size(); i++) {
                LibraryParameter p = draft.parameters().get(i);
                parameters.add(new LibraryParameter(p.name(), types.get(i).getValue(), p.defaultValue(),
                        new LocalizedText(descriptions.get(i)[0].getText(), descriptions.get(i)[1].getText())));
            }
            List<String> tagList = new ArrayList<>();
            for (String t : tags.getText().split(",")) {
                if (!t.isBlank()) {
                    tagList.add(t.strip());
                }
            }
            LibraryQuery q = new LibraryQuery(library.getValue(), id.getText().strip(), null,
                    new LocalizedText(titleDe.getText(), titleEn.getText()),
                    new LocalizedText(descDe.getText(), descEn.getText()), draft.source(), tagList, parameters,
                    draft.columns(), draft.sql());
            return adoption.locate(q);
        };
        ButtonType ok = new ButtonType(tr("In Bibliothek übernehmen"), ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().setAll(ok,
                new ButtonType(tr("Abbrechen"), ButtonBar.ButtonData.CANCEL_CLOSE));
        dialog.getDialogPane().lookupButton(ok).addEventFilter(ActionEvent.ACTION, e -> {
            List<String> found = adoption.problems(result.get());
            if (!found.isEmpty()) {
                problems.setText(String.join("\n", found));
                problems.setManaged(true);
                problems.setVisible(true);
                dialog.getDialogPane().getScene().getWindow().sizeToScene();
                e.consume();
            }
        });
        dialog.setResultConverter(b -> b == ok ? result.get() : null);
        Platform.runLater(titleDe::requestFocus);
        return dialog;
    }

    /** Eine Zeile im Dialog „Bibliotheken verwalten“. */
    private record LibraryRow(TextField id, TextField path, CheckBox readOnly, TextField description) {

        static LibraryRow of(LibraryConfig c) {
            TextField desc = new TextField(c.description() == null ? "" : c.description());
            desc.setPromptText(tr("z. B. Zentrale Abfragen"));
            TextField path = new TextField(c.path() == null ? "" : c.path());
            path.setPromptText(tr("Ordner, z. B. \\\\server\\ppt\\bibliothek"));
            return new LibraryRow(new TextField(c.id() == null ? "" : c.id()), path,
                    new CheckBox(tr("schreibgeschützt")), desc);
        }

        LibraryConfig value() {
            String d = description.getText() == null ? "" : description.getText().strip();
            return new LibraryConfig(id.getText() == null ? "" : id.getText().strip(),
                    path.getText() == null ? "" : path.getText().strip(), readOnly.isSelected(),
                    d.isEmpty() ? null : d);
        }
    }

    /**
     * „Bibliotheken verwalten“: Bibliotheken anlegen, entfernen und ordnen (Reihenfolge = Suchreihenfolge kurzer
     * Referenzen). „Speichern“ bleibt wirkungslos, solange die Liste Fehler hat.
     */
    static Dialog<LibrariesConfig> librariesDialog(Window owner, LibrariesConfig config, Path baseDir) {
        Dialog<LibrariesConfig> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle(tr("Abfrage-Bibliothek"));
        dialog.setHeaderText(tr("Bibliotheken verwalten"));
        List<LibraryRow> rows = new ArrayList<>();
        for (LibraryConfig c : config.libraries()) {
            LibraryRow row = LibraryRow.of(c);
            row.readOnly().setSelected(c.readOnly());
            rows.add(row);
        }
        GridPane grid = new GridPane();
        grid.setId("librariesGrid");
        grid.setHgap(8);
        grid.setVgap(6);
        Runnable[] rebuild = new Runnable[1];
        rebuild[0] = () -> {
            grid.getChildren().clear();
            grid.addRow(0, header(tr("ID")), header(tr("Ordner")), new Label(), header(tr("Beschreibung")));
            for (int i = 0; i < rows.size(); i++) {
                LibraryRow row = rows.get(i);
                int index = i;
                row.id().setId("library-id-" + i);
                row.id().setPrefColumnCount(8);
                row.id().setMinWidth(110);
                row.readOnly().setMinWidth(Region.USE_PREF_SIZE);
                row.description().setMinWidth(170);
                row.path().setId("library-path-" + i);
                row.path().setPrefColumnCount(24);
                row.path().setMinWidth(220);
                row.readOnly().setId("library-readonly-" + i);
                row.description().setId("library-desc-" + i);
                Button browse = iconButton(Feather.FOLDER, tr("Ordner wählen …"), "library-browse-" + i);
                browse.setOnAction(e -> {
                    javafx.stage.DirectoryChooser chooser = new javafx.stage.DirectoryChooser();
                    chooser.setTitle(tr("Ordner der Bibliothek wählen"));
                    if (baseDir != null && baseDir.toFile().isDirectory()) {
                        chooser.setInitialDirectory(baseDir.toFile());
                    }
                    java.io.File dir = chooser.showDialog(dialog.getDialogPane().getScene().getWindow());
                    if (dir != null) {
                        Path chosen = dir.toPath().toAbsolutePath().normalize();
                        row.path().setText(baseDir != null && chosen.startsWith(baseDir.toAbsolutePath().normalize())
                                ? baseDir.toAbsolutePath().normalize().relativize(chosen).toString()
                                        .replace('\\', '/')
                                : chosen.toString());
                    }
                });
                Button up = iconButton(Feather.ARROW_UP, tr("Nach oben (wird früher durchsucht)"), "library-up-" + i);
                up.setDisable(i == 0);
                up.setOnAction(e -> {
                    rows.add(index - 1, rows.remove(index));
                    rebuild[0].run();
                });
                Button remove = iconButton(Feather.X, tr("Entfernen (die Dateien bleiben erhalten)"),
                        "library-remove-" + i);
                remove.setOnAction(e -> {
                    rows.remove(index);
                    rebuild[0].run();
                });
                HBox pathBox = new HBox(4, row.path(), browse);
                HBox.setHgrow(row.path(), Priority.ALWAYS);
                grid.addRow(i + 1, row.id(), pathBox, row.readOnly(), row.description(), new HBox(2, up, remove));
                GridPane.setHgrow(pathBox, Priority.ALWAYS);
            }
        };
        rebuild[0].run();
        Button add = new Button(tr("Bibliothek hinzufügen"), Icons.of(Feather.PLUS));
        add.setId("addLibrary");
        add.getStyleClass().add(Styles.FLAT);
        add.setOnAction(e -> {
            rows.add(LibraryRow.of(new LibraryConfig("bibliothek-" + (rows.size() + 1), "", false, null)));
            rebuild[0].run();
            rows.getLast().id().requestFocus();
        });
        Label intro = new Label(tr("Kurze Referenzen (ordner/name) werden in dieser Reihenfolge gesucht: Es gilt die "
                + "erste Bibliothek, die die Abfrage enthält. Pfade gelten relativ zu %s oder absolut, auch als "
                + "Netzlaufwerk (\\\\server\\freigabe); %%USERPROFILE%% und ${NAME} werden durch Umgebungsvariablen "
                + "ersetzt. Schreibgeschützte Bibliotheken lassen sich hier nicht bearbeiten.",
                LibrariesConfig.FILE_NAME));
        intro.setWrapText(true);
        intro.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
        Label problems = new Label();
        problems.setId("librariesProblems");
        problems.setWrapText(true);
        problems.getStyleClass().add(Styles.DANGER);
        problems.setManaged(false);
        problems.setVisible(false);
        VBox content = new VBox(12, intro, grid, add, problems);
        content.setPrefWidth(900);
        content.setMinWidth(860);
        dialog.getDialogPane().setContent(content);
        dialog.setResizable(true);

        java.util.function.Supplier<LibrariesConfig> result = () -> new LibrariesConfig(
                rows.stream().map(LibraryRow::value).toList());
        ButtonType ok = new ButtonType(tr("Speichern"), ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().setAll(ok,
                new ButtonType(tr("Abbrechen"), ButtonBar.ButtonData.CANCEL_CLOSE));
        dialog.getDialogPane().lookupButton(ok).addEventFilter(ActionEvent.ACTION, e -> {
            List<String> found = result.get().problems();
            if (!found.isEmpty()) {
                problems.setText(String.join("\n", found));
                problems.setManaged(true);
                problems.setVisible(true);
                dialog.getDialogPane().getScene().getWindow().sizeToScene();
                e.consume();
            }
        });
        dialog.setResultConverter(b -> b == ok ? result.get() : null);
        return dialog;
    }

    private static Button iconButton(Feather icon, String tooltip, String id) {
        Button button = new Button(null, Icons.of(icon));
        button.setId(id);
        button.getStyleClass().addAll(Styles.BUTTON_ICON, Styles.FLAT);
        button.setTooltip(new javafx.scene.control.Tooltip(tooltip));
        return button;
    }

    private static TextArea area(String text, String id) {
        TextArea area = new TextArea(text);
        area.setId(id);
        area.setPrefRowCount(2);
        area.setWrapText(true);
        return area;
    }

    private static Label label(String text) {
        Label label = new Label(text);
        label.setMinWidth(Region.USE_PREF_SIZE);
        return label;
    }

    private static Label header(String text) {
        Label label = new Label(text);
        label.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
        return label;
    }

    /** Typ wie in der Parameterliste der Präsentation. */
    static StringConverter<ParameterType> typeConverter() {
        return new StringConverter<>() {
            @Override
            public String toString(ParameterType t) {
                return t == null ? "" : typeLabel(t);
            }

            @Override
            public ParameterType fromString(String s) {
                return null;
            }
        };
    }

    static String typeLabel(ParameterType t) {
        return switch (t) {
            case DATE -> tr("Datum");
            case NUMBER -> tr("Zahl");
            case STRING -> tr("Text");
        };
    }
}
