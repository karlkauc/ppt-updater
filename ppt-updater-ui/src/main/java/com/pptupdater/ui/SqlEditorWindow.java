package com.pptupdater.ui;

import static com.pptupdater.core.i18n.I18n.tr;

import atlantafx.base.theme.Styles;
import java.util.Optional;
import javafx.application.Platform;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.SplitPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Window;

/**
 * Großes Fenster zum Bearbeiten einer Abfrage: SQL-Editor mit Zeilennummern und Autovervollständigung, daneben die
 * Tabellen und Spalten der Datenquelle. Größe wird gemerkt.
 */
final class SqlEditorWindow {

    private static final double DEFAULT_WIDTH = 1100;
    private static final double DEFAULT_HEIGHT = 700;

    private SqlEditorWindow() {
    }

    /**
     * Zeigt das Fenster und wartet.
     *
     * @return der bearbeitete Text bei „Übernehmen“, sonst leer
     */
    static Optional<String> edit(Window owner, String title, String text, SqlEditor.CompletionSource completion,
                                 SchemaCache schema, String sourceId, AppSettings settings) {
        Dialog<String> dialog = create(owner, title, text, completion, schema, sourceId, settings);
        return dialog.showAndWait();
    }

    /** Dialog anlegen, ohne ihn zu zeigen (auch für Tests). */
    static Dialog<String> create(Window owner, String title, String text, SqlEditor.CompletionSource completion,
                                 SchemaCache schema, String sourceId, AppSettings settings) {
        Dialog<String> dialog = new Dialog<>();
        if (owner != null) {
            dialog.initOwner(owner);
            if (owner.getScene() != null) {
                dialog.getDialogPane().getStylesheets().addAll(owner.getScene().getStylesheets());
            }
        }
        dialog.initModality(Modality.WINDOW_MODAL);
        dialog.setTitle(title);
        dialog.setResizable(true);

        SqlEditor editor = new SqlEditor(text);
        editor.setId("largeSqlEditor");
        editor.setCompletionSource(completion);
        editor.setMinHeight(200);
        VBox.setVgrow(editor, Priority.ALWAYS);
        Label keys = new Label(tr("Strg+Leertaste: Vorschläge · Strg+/: Zeilen aus-/einkommentieren · "
                + "Tab/Umschalt+Tab: einrücken · Strg+Enter: Übernehmen"));
        keys.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
        keys.setWrapText(true);
        VBox left = new VBox(8, editor, keys);

        TableBrowser browser = new TableBrowser("largeTable", name -> {
            editor.replaceSelection(name);
            editor.requestFocus();
        });
        if (sourceId != null) {
            schema.request(sourceId, () -> browser.show(sourceId, schema.state(sourceId)));
        }
        browser.show(sourceId, schema.state(sourceId));
        Label tablesTitle = new Label(sourceId == null ? tr("Tabellen") : tr("Tabellen in %s", sourceId));
        tablesTitle.getStyleClass().add(Styles.TITLE_4);
        VBox.setVgrow(browser, Priority.ALWAYS);
        VBox right = new VBox(8, tablesTitle, browser);

        SplitPane split = new SplitPane(left, right);
        split.setDividerPositions(settings.size("sqlWindow.divider", 0.7));
        javafx.scene.layout.StackPane content = new javafx.scene.layout.StackPane(split);
        content.setPadding(new javafx.geometry.Insets(12, 12, 0, 12));
        dialog.getDialogPane().setContent(content);
        double width = settings.size("sqlWindow.width", DEFAULT_WIDTH);
        double height = settings.size("sqlWindow.height", DEFAULT_HEIGHT);
        dialog.getDialogPane().setPrefSize(width, height);
        dialog.getDialogPane().setMinSize(500, 300);

        ButtonType ok = new ButtonType(tr("Übernehmen"), ButtonBar.ButtonData.OK_DONE);
        ButtonType cancel = new ButtonType(tr("Abbrechen"), ButtonBar.ButtonData.CANCEL_CLOSE);
        dialog.getDialogPane().getButtonTypes().setAll(ok, cancel);
        dialog.setResultConverter(b -> b == ok ? editor.getText() : null);
        editor.area().addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == javafx.scene.input.KeyCode.ENTER && e.isShortcutDown()) {
                e.consume();
                dialog.setResult(editor.getText());
                dialog.close();
            }
        });
        dialog.setOnHidden(e -> {
            settings.setSize("sqlWindow.width", dialog.getWidth());
            settings.setSize("sqlWindow.height", dialog.getHeight());
            if (!split.getDividers().isEmpty()) {
                settings.setSize("sqlWindow.divider", split.getDividers().getFirst().getPosition());
            }
        });
        dialog.setOnShowing(e -> {
            dialog.setWidth(width);
            dialog.setHeight(height);
        });
        dialog.setOnShown(e -> Platform.runLater(() -> {
            editor.requestFocus();
            editor.area().moveTo(0);
        }));
        return dialog;
    }
}
