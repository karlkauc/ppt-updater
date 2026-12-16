package com.pptupdater.ui;

import static com.pptupdater.core.i18n.I18n.tr;

import java.io.File;
import java.nio.file.Path;
import java.util.Optional;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.TextInputDialog;
import javafx.stage.FileChooser;
import javafx.stage.Window;

/** Questions to the user; replaceable so that tests can answer them. */
public interface Dialogs {

    /** @return true if the user confirms */
    boolean confirm(String title, String text, String confirmLabel);

    /** Message with a single "OK" button. */
    void inform(String title, String text);

    /** Answer to the question about unsaved changes. */
    enum SaveChoice { SAVE, DONT_SAVE, CANCEL }

    /**
     * Question as in Office: "Do you want to save the changes to …?" with Save, Don't Save and
     * Cancel.
     */
    SaveChoice askSave(String question, String text);

    /** Text input, e.g. a name; empty if cancelled. */
    Optional<String> askText(String title, String label, String initial);

    /** Choose a file; empty if cancelled. */
    Optional<Path> chooseFile(String title, String description, String... patterns);

    /** Choose a file, starting in the folder {@code initialDir} (if present); empty if cancelled. */
    default Optional<Path> chooseFile(String title, Path initialDir, String description, String... patterns) {
        return chooseFile(title, description, patterns);
    }

    /** Hidden password input; empty if cancelled or empty. */
    Optional<String> askPassword(String title, String label);

    /** Choose a target for saving, prefilled with {@code initial}; empty if cancelled. */
    Optional<Path> chooseSaveFile(String title, Path initial, String description, String... patterns);

    /** Choose a query from the query library, preselected {@code current}; empty if cancelled. */
    Optional<com.pptupdater.core.library.LibraryQuery> chooseLibraryQuery(
            java.util.List<com.pptupdater.core.library.LibraryQuery> queries,
            com.pptupdater.core.library.LibraryQuery current);

    /**
     * "Add to library": let the user complete title, description and parameters of the proposal.
     *
     * @return the query to create (with file, checked); empty if cancelled
     */
    Optional<com.pptupdater.core.library.LibraryQuery> adoptLibraryQuery(LibraryAdoption adoption);

    /**
     * "Manage libraries": edit the list of query libraries ({@code libraries.json}).
     *
     * @param config  current list
     * @param baseDir folder of {@code libraries.json} (relative paths, folder choice)
     * @return changed list without errors; empty if cancelled
     */
    Optional<com.pptupdater.core.library.LibrariesConfig> editLibraries(
            com.pptupdater.core.library.LibrariesConfig config, Path baseDir);

    /** Default: JavaFX dialogs over the main window. */
    static Dialogs javafx(Window owner) {
        return new Dialogs() {
            @Override
            public boolean confirm(String title, String text, String confirmLabel) {
                ButtonType ok = new ButtonType(confirmLabel, ButtonBar.ButtonData.OK_DONE);
                ButtonType cancel = new ButtonType(tr("Abbrechen"), ButtonBar.ButtonData.CANCEL_CLOSE);
                Alert alert = new Alert(Alert.AlertType.CONFIRMATION, text, ok, cancel);
                alert.initOwner(owner);
                alert.setHeaderText(title);
                return alert.showAndWait().filter(ok::equals).isPresent();
            }

            @Override
            public void inform(String title, String text) {
                Alert alert = new Alert(Alert.AlertType.INFORMATION, text,
                        new ButtonType(tr("OK"), ButtonBar.ButtonData.OK_DONE));
                alert.initOwner(owner);
                alert.setTitle("PPT Updater");
                alert.setHeaderText(title);
                alert.showAndWait();
            }

            @Override
            public SaveChoice askSave(String question, String text) {
                ButtonType save = new ButtonType(tr("Speichern"), ButtonBar.ButtonData.YES);
                ButtonType dontSave = new ButtonType(tr("Nicht speichern"), ButtonBar.ButtonData.NO);
                ButtonType cancel = new ButtonType(tr("Abbrechen"), ButtonBar.ButtonData.CANCEL_CLOSE);
                Alert alert = new Alert(Alert.AlertType.WARNING, text, save, dontSave, cancel);
                alert.initOwner(owner);
                alert.setTitle("PPT Updater");
                alert.setHeaderText(question);
                ButtonType choice = alert.showAndWait().orElse(cancel);
                return choice == save ? SaveChoice.SAVE : choice == dontSave ? SaveChoice.DONT_SAVE
                        : SaveChoice.CANCEL;
            }

            @Override
            public Optional<String> askText(String title, String label, String initial) {
                TextInputDialog dialog = new TextInputDialog(initial);
                dialog.initOwner(owner);
                dialog.setHeaderText(title);
                dialog.setContentText(label);
                // own buttons instead of the JavaFX default texts (those follow the Windows language)
                ButtonType ok = new ButtonType(tr("OK"), ButtonBar.ButtonData.OK_DONE);
                dialog.getDialogPane().getButtonTypes().setAll(ok,
                        new ButtonType(tr("Abbrechen"), ButtonBar.ButtonData.CANCEL_CLOSE));
                return dialog.showAndWait().map(String::strip).filter(s -> !s.isEmpty());
            }

            @Override
            public Optional<Path> chooseFile(String title, String description, String... patterns) {
                FileChooser chooser = new FileChooser();
                chooser.setTitle(title);
                chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(description, patterns));
                File file = chooser.showOpenDialog(owner);
                return Optional.ofNullable(file).map(File::toPath);
            }

            @Override
            public Optional<Path> chooseFile(String title, Path initialDir, String description, String... patterns) {
                FileChooser chooser = new FileChooser();
                chooser.setTitle(title);
                chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(description, patterns));
                if (initialDir != null && initialDir.toFile().isDirectory()) {
                    chooser.setInitialDirectory(initialDir.toFile());
                }
                File file = chooser.showOpenDialog(owner);
                return Optional.ofNullable(file).map(File::toPath);
            }

            @Override
            public Optional<String> askPassword(String title, String label) {
                javafx.scene.control.Dialog<String> dialog = new javafx.scene.control.Dialog<>();
                dialog.initOwner(owner);
                dialog.setTitle(tr("Passwort"));
                dialog.setHeaderText(title);
                javafx.scene.control.PasswordField field = new javafx.scene.control.PasswordField();
                field.setPromptText(label);
                dialog.getDialogPane().setContent(new javafx.scene.layout.VBox(8,
                        new javafx.scene.control.Label(label), field));
                ButtonType ok = new ButtonType(tr("Speichern"), ButtonBar.ButtonData.OK_DONE);
                dialog.getDialogPane().getButtonTypes().addAll(ok,
                        new ButtonType(tr("Abbrechen"), ButtonBar.ButtonData.CANCEL_CLOSE));
                dialog.setResultConverter(b -> b == ok ? field.getText() : null);
                javafx.application.Platform.runLater(field::requestFocus);
                return dialog.showAndWait().filter(s -> !s.isEmpty());
            }

            @Override
            public Optional<com.pptupdater.core.library.LibraryQuery> chooseLibraryQuery(
                    java.util.List<com.pptupdater.core.library.LibraryQuery> queries,
                    com.pptupdater.core.library.LibraryQuery current) {
                return LibraryDialogs.pick(owner, queries, current);
            }

            @Override
            public Optional<com.pptupdater.core.library.LibraryQuery> adoptLibraryQuery(LibraryAdoption adoption) {
                return LibraryDialogs.adopt(owner, adoption);
            }

            @Override
            public Optional<com.pptupdater.core.library.LibrariesConfig> editLibraries(
                    com.pptupdater.core.library.LibrariesConfig config, Path baseDir) {
                return LibraryDialogs.librariesDialog(owner, config, baseDir).showAndWait();
            }

            @Override
            public Optional<Path> chooseSaveFile(String title, Path initial, String description,
                                                 String... patterns) {
                FileChooser chooser = new FileChooser();
                chooser.setTitle(title);
                chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(description, patterns));
                if (initial != null) {
                    if (initial.getParent() != null && initial.getParent().toFile().isDirectory()) {
                        chooser.setInitialDirectory(initial.getParent().toFile());
                    }
                    chooser.setInitialFileName(initial.getFileName().toString());
                }
                File file = chooser.showSaveDialog(owner);
                return Optional.ofNullable(file).map(File::toPath);
            }
        };
    }
}
