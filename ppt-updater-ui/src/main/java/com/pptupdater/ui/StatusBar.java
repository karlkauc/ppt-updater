package com.pptupdater.ui;

import com.pptupdater.core.i18n.I18n;
import java.util.Locale;
import java.util.function.Consumer;
import javafx.beans.value.ObservableValue;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Separator;
import javafx.scene.control.Tooltip;
import javafx.geometry.Orientation;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import org.kordamp.ikonli.feather.Feather;

import static com.pptupdater.core.i18n.I18n.tr;

/** Status bar at the bottom as in Office: status of the page, selection, workspace, language and version. */
final class StatusBar extends HBox {

    /** German text "Bereit"; only for older callers, otherwise use {@link #ready()}. */

    private final Label status = new Label(ready());
    private final Label detail = new Label();
    private final Button workspace = new Button();
    private final ToggleGroup languages = new ToggleGroup();

    StatusBar(String workspaceName, String workspacePath, Runnable openWorkspace, I18n.Language language,
              Consumer<I18n.Language> switchLanguage) {
        getStyleClass().add("status-bar");
        setAlignment(Pos.CENTER_LEFT);
        status.setId("statusText");
        detail.setId("statusDetail");
        detail.setMinWidth(0);
        workspace.setId("workspaceLabel");
        workspace.setText(workspaceName);
        workspace.setGraphic(Icons.of(Feather.FOLDER));
        workspace.getStyleClass().setAll("button", "status-item");
        workspace.setFocusTraversable(false);
        workspace.setTooltip(new Tooltip(tr("%s\nKlicken: anderes Arbeitsverzeichnis öffnen", workspacePath)));
        workspace.setOnAction(e -> openWorkspace.run());
        Label version = new Label(tr("Version %s", com.pptupdater.core.PptUpdater.VERSION));
        version.getStyleClass().add("version");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        getChildren().addAll(status, separator(), detail, spacer, workspace, separator(),
                languageButton(language, switchLanguage), separator(), version);
    }

    /** Status text "Ready" in the selected language. */
    static String ready() {
        return tr("Bereit");
    }

    /** Switch the language of the user interface; takes effect immediately. */
    private MenuButton languageButton(I18n.Language selected, Consumer<I18n.Language> switchLanguage) {
        MenuButton button = new MenuButton(I18n.english() ? "EN" : "DE", Icons.of(Feather.GLOBE));
        button.setId("languageButton");
        button.getStyleClass().addAll("status-item", "status-menu");
        button.setFocusTraversable(false);
        button.setTooltip(new Tooltip(tr("Sprache der Oberfläche")));
        for (I18n.Language language : I18n.Language.values()) {
            RadioMenuItem item = new RadioMenuItem(label(language));
            item.setId("languageMenu-" + language.name().toLowerCase(Locale.ROOT));
            item.setUserData(language);
            item.setToggleGroup(languages);
            item.setSelected(language == selected);
            item.setOnAction(e -> switchLanguage.accept(language));
            button.getItems().add(item);
        }
        return button;
    }

    /** Set the check mark at the saved language choice (e.g. after switching was cancelled). */
    void showLanguage(I18n.Language language) {
        languages.getToggles().forEach(t -> t.setSelected(t.getUserData() == language));
    }

    /** Name of a language; Deutsch and English always appear in their own language. */
    static String label(I18n.Language language) {
        return switch (language) {
            case SYSTEM -> tr("Wie Windows");
            case GERMAN -> "Deutsch";
            case ENGLISH -> "English";
        };
    }

    private static Separator separator() {
        Separator separator = new Separator(Orientation.VERTICAL);
        separator.getStyleClass().add("status-separator");
        return separator;
    }

    /** Bind the status text and selection to the current page. */
    void bind(ObservableValue<String> statusText, ObservableValue<String> detailText) {
        status.textProperty().unbind();
        detail.textProperty().unbind();
        status.textProperty().bind(statusText);
        detail.textProperty().bind(detailText);
    }

    String status() {
        return status.getText();
    }
}
