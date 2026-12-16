package com.pptupdater.ui;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.data.TableInfo;
import java.util.Collection;
import java.util.List;
import java.util.function.DoubleConsumer;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.geometry.Bounds;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.stage.Popup;
import org.fxmisc.flowless.VirtualizedScrollPane;
import org.fxmisc.richtext.CodeArea;
import org.fxmisc.richtext.LineNumberFactory;

/**
 * SQL-Eingabefeld mit Hervorhebung (RichTextFX). Bietet die von {@code TextArea} gewohnten Methoden
 * ({@code textProperty}, {@code setText}, {@code setPromptText} …), damit die Formulare unverändert bleiben.
 *
 * <p>Dazu: Zeilennummern, Ziehgriff unten rechts für die Höhe, Autovervollständigung (Strg+Leertaste, nach
 * {@code .} und {@code :} automatisch), Einrückung der Vorzeile bei Enter, Tab als vier Leerzeichen und
 * Strg+/ zum Aus- und Einkommentieren.
 */
public final class SqlEditor extends StackPane {

    private static final double LINE_HEIGHT = 17;
    private static final String INDENT = "    ";
    private static final KeyCombination COMPLETE = new KeyCodeCombination(KeyCode.SPACE,
            KeyCombination.SHORTCUT_DOWN);
    private static final KeyCombination COMMENT = new KeyCodeCombination(KeyCode.SLASH, KeyCombination.SHORTCUT_DOWN);
    private static final KeyCombination COMMENT_NUMPAD = new KeyCodeCombination(KeyCode.DIVIDE,
            KeyCombination.SHORTCUT_DOWN);
    private static final KeyCombination EXPAND = new KeyCodeCombination(KeyCode.E, KeyCombination.SHORTCUT_DOWN,
            KeyCombination.SHIFT_DOWN);

    /** Liefert Tabellen und Parameter für die Autovervollständigung. */
    public interface CompletionSource {

        /**
         * Tabellen der Datenquelle; sind sie noch nicht geladen, leer – {@code onLoaded} läuft dann nach dem Laden.
         */
        List<TableInfo> tables(Runnable onLoaded);

        /** Namen der Parameter ohne Doppelpunkt. */
        Collection<String> parameters();
    }

    private final CodeArea area = new CodeArea();
    private final StringProperty text = new SimpleStringProperty(this, "text", "");
    private final Label prompt = new Label();
    private final Region grip = new Region();
    private final Popup popup = new Popup();
    private final ListView<SqlCompletion.Suggestion> suggestions = new ListView<>();
    private SqlCompletion.Result shown;
    private CompletionSource completion;
    private Runnable onExpand;
    private DoubleConsumer onResized;
    private double dragStartY;
    private double dragStartHeight;

    public SqlEditor() {
        this("");
    }

    public SqlEditor(String initial) {
        getStyleClass().add("sql-editor");
        area.getStyleClass().add("sql-area");
        area.setWrapText(true);
        area.setParagraphGraphicFactory(LineNumberFactory.get(area));
        prompt.getStyleClass().add("sql-prompt");
        prompt.setWrapText(true);
        area.setPlaceholder(prompt);
        area.textProperty().addListener((o, a, v) -> {
            area.setStyleSpans(0, SqlHighlighter.styleSpans(v));
            if (!v.equals(text.get())) {
                text.set(v);
            }
        });
        text.addListener((o, a, v) -> {
            String value = v == null ? "" : v;
            if (!value.equals(area.getText())) {
                area.replaceText(value);
                area.moveTo(0);
                area.getUndoManager().forgetHistory();
            }
        });
        getChildren().addAll(new VirtualizedScrollPane<>(area), grip);
        buildGrip();
        buildPopup();
        area.addEventFilter(KeyEvent.KEY_PRESSED, this::keyPressed);
        area.addEventHandler(KeyEvent.KEY_TYPED, this::keyTyped);
        area.focusedProperty().addListener((o, a, focused) -> {
            if (!focused) {
                hideCompletion();
            }
        });
        area.caretPositionProperty().addListener((o, a, v) -> {
            if (popup.isShowing() && shown != null && (v < shown.replaceFrom() || v > area.getLength())) {
                hideCompletion();
            }
        });
        setPrefRowCount(5);
        setText(initial == null ? "" : initial);
    }

    private void buildGrip() {
        grip.getStyleClass().add("sql-grip");
        grip.setCursor(Cursor.S_RESIZE);
        grip.setManaged(false);
        grip.resize(14, 14);
        grip.setOnMousePressed(e -> {
            dragStartY = e.getScreenY();
            dragStartHeight = getHeight();
            e.consume();
        });
        grip.setOnMouseDragged(e -> {
            double height = Math.max(getMinHeight(), dragStartHeight + e.getScreenY() - dragStartY);
            setPrefHeight(height);
            e.consume();
        });
        grip.setOnMouseReleased(e -> {
            if (onResized != null) {
                onResized.accept(getPrefHeight());
            }
        });
    }

    @Override
    protected void layoutChildren() {
        super.layoutChildren();
        grip.relocate(getWidth() - grip.getWidth() - 1, getHeight() - grip.getHeight() - 1);
        grip.toFront();
    }

    private void buildPopup() {
        suggestions.getStyleClass().add("sql-completion");
        suggestions.setPrefWidth(360);
        suggestions.setPrefHeight(220);
        suggestions.setFocusTraversable(false);
        suggestions.setCellFactory(v -> new ListCell<>() {
            @Override
            protected void updateItem(SqlCompletion.Suggestion item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                    return;
                }
                Label name = new Label(item.text());
                name.getStyleClass().add("sql-completion-name");
                Region spacer = new Region();
                HBox.setHgrow(spacer, Priority.ALWAYS);
                Label kind = new Label(kindLabel(item));
                kind.getStyleClass().add("sql-completion-kind");
                HBox box = new HBox(8, name, spacer, kind);
                box.setAlignment(Pos.CENTER_LEFT);
                setText(null);
                setGraphic(box);
            }
        });
        suggestions.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2) {
                accept();
            }
        });
        popup.getContent().add(suggestions);
        popup.setAutoHide(true);
        popup.setOnHidden(e -> shown = null);
    }

    private static String kindLabel(SqlCompletion.Suggestion s) {
        return switch (s.kind()) {
            case COLUMN -> s.detail() == null ? tr("Spalte") : tr("Spalte · %s", s.detail());
            case TABLE -> tr("Tabelle");
            case KEYWORD -> tr("Schlüsselwort");
            case PARAMETER -> tr("Parameter");
        };
    }

    private void keyPressed(KeyEvent e) {
        if (popup.isShowing()) {
            switch (e.getCode()) {
                case UP -> {
                    move(-1);
                    e.consume();
                    return;
                }
                case DOWN -> {
                    move(1);
                    e.consume();
                    return;
                }
                case PAGE_UP -> {
                    move(-8);
                    e.consume();
                    return;
                }
                case PAGE_DOWN -> {
                    move(8);
                    e.consume();
                    return;
                }
                case ENTER, TAB -> {
                    if (!e.isShortcutDown()) {
                        accept();
                        e.consume();
                        return;
                    }
                }
                case ESCAPE -> {
                    hideCompletion();
                    e.consume();
                    return;
                }
                default -> {
                    // weiter unten
                }
            }
        }
        if (!area.isEditable()) {
            return;
        }
        if (COMPLETE.match(e)) {
            showCompletion(true);
            e.consume();
        } else if (EXPAND.match(e)) {
            if (onExpand != null) {
                onExpand.run();
                e.consume();
            }
        } else if (COMMENT.match(e) || COMMENT_NUMPAD.match(e)) {
            toggleComment();
            e.consume();
        } else if (e.getCode() == KeyCode.ENTER && !e.isShortcutDown() && !e.isAltDown() && !e.isShiftDown()) {
            newLineWithIndent();
            e.consume();
        } else if (e.getCode() == KeyCode.TAB && !e.isShortcutDown() && !e.isAltDown()) {
            if (e.isShiftDown()) {
                outdent();
            } else {
                area.replaceSelection(INDENT);
            }
            e.consume();
        }
    }

    private void keyTyped(KeyEvent e) {
        String c = e.getCharacter();
        if (c == null || c.isEmpty() || !area.isEditable()) {
            return;
        }
        if (".".equals(c) || ":".equals(c)) {
            showCompletion(false);
        } else if (popup.isShowing()) {
            showCompletion(false);
        }
    }

    private void newLineWithIndent() {
        int paragraph = area.getCurrentParagraph();
        String line = area.getParagraph(paragraph).getText();
        int i = 0;
        while (i < line.length() && (line.charAt(i) == ' ' || line.charAt(i) == '\t')) {
            i++;
        }
        int column = area.getCaretColumn();
        area.replaceSelection("\n" + line.substring(0, Math.min(i, column)));
        area.requestFollowCaret();
    }

    private void outdent() {
        int paragraph = area.getCurrentParagraph();
        String line = area.getParagraph(paragraph).getText();
        int remove = 0;
        while (remove < INDENT.length() && remove < line.length() && line.charAt(remove) == ' ') {
            remove++;
        }
        if (remove > 0) {
            int start = area.getAbsolutePosition(paragraph, 0);
            area.deleteText(start, start + remove);
        }
    }

    /** Strg+/: gewählte Zeilen (oder die aktuelle) mit {@code -- } aus- bzw. wieder einkommentieren. */
    void toggleComment() {
        var selection = area.getSelection();
        int first = area.offsetToPosition(selection.getStart(), org.fxmisc.richtext.model.TwoDimensional.Bias.Forward)
                .getMajor();
        int last = area.offsetToPosition(Math.max(selection.getStart(), selection.getEnd()
                - (selection.getLength() > 0 ? 1 : 0)), org.fxmisc.richtext.model.TwoDimensional.Bias.Forward)
                .getMajor();
        boolean allCommented = true;
        for (int p = first; p <= last; p++) {
            String line = area.getParagraph(p).getText();
            if (!line.isBlank() && !line.stripLeading().startsWith("--")) {
                allCommented = false;
                break;
            }
        }
        for (int p = last; p >= first; p--) {
            String line = area.getParagraph(p).getText();
            int start = area.getAbsolutePosition(p, 0);
            if (allCommented) {
                int at = line.indexOf("--");
                if (at >= 0) {
                    int len = line.startsWith("-- ", at) ? 3 : 2;
                    area.deleteText(start + at, start + at + len);
                }
            } else if (!line.isBlank() || first == last) {
                area.insertText(start, "-- ");
            }
        }
    }

    /** Vorschläge an der Cursorposition zeigen; {@code explicit}: auch ohne angefangenes Wort. */
    void showCompletion(boolean explicit) {
        if (!area.isEditable() || getScene() == null || getScene().getWindow() == null) {
            return;
        }
        List<TableInfo> tables = completion == null ? List.of() : completion.tables(() -> {
            if (popup.isShowing() || explicit && area.isFocused()) {
                showCompletion(explicit);
            }
        });
        Collection<String> params = completion == null ? List.of() : completion.parameters();
        SqlCompletion.Result result = SqlCompletion.complete(area.getText(), area.getCaretPosition(), tables, params);
        boolean afterTrigger = result.replaceFrom() > 0
                && ".:".indexOf(area.getText().charAt(result.replaceFrom() - 1)) >= 0;
        if (result.isEmpty() || !explicit && !popup.isShowing() && !afterTrigger) {
            hideCompletion();
            return;
        }
        if (!explicit && result.suggestions().size() == 1
                && result.suggestions().getFirst().text().equalsIgnoreCase(result.prefix())) {
            hideCompletion();
            return;
        }
        shown = result;
        suggestions.getItems().setAll(result.suggestions());
        suggestions.getSelectionModel().selectFirst();
        suggestions.scrollTo(0);
        if (!popup.isShowing()) {
            popup.getScene().getStylesheets().setAll(getScene().getStylesheets());
            Bounds caret = area.getCaretBounds().orElse(null);
            Bounds self = localToScreen(getBoundsInLocal());
            double x = caret != null ? caret.getMinX() : self == null ? 0 : self.getMinX();
            double y = caret != null ? caret.getMaxY() + 2 : self == null ? 0 : self.getMaxY();
            popup.show(area, x, y);
        }
    }

    private void move(int delta) {
        int size = suggestions.getItems().size();
        if (size == 0) {
            return;
        }
        int index = Math.max(0, Math.min(size - 1, suggestions.getSelectionModel().getSelectedIndex() + delta));
        suggestions.getSelectionModel().select(index);
        suggestions.scrollTo(Math.max(0, index - 3));
    }

    /** Gewählten Vorschlag übernehmen (ersetzt das angefangene Wort). */
    void accept() {
        SqlCompletion.Suggestion s = suggestions.getSelectionModel().getSelectedItem();
        SqlCompletion.Result r = shown;
        hideCompletion();
        if (s == null || r == null) {
            return;
        }
        int end = Math.min(area.getCaretPosition(), area.getLength());
        area.replaceText(r.replaceFrom(), Math.max(r.replaceFrom(), end), s.text());
        area.moveTo(r.replaceFrom() + s.text().length());
        area.requestFocus();
    }

    void hideCompletion() {
        if (popup.isShowing()) {
            popup.hide();
        }
        shown = null;
    }

    /** Sichtbare Vorschläge (für Tests). */
    List<SqlCompletion.Suggestion> visibleSuggestions() {
        return popup.isShowing() ? List.copyOf(suggestions.getItems()) : List.of();
    }

    public void setCompletionSource(CompletionSource source) {
        this.completion = source;
    }

    /** Aktion für Strg+Umschalt+E (großer Editor). */
    public void setOnExpand(Runnable action) {
        this.onExpand = action;
    }

    /** Wird nach dem Ziehen am Griff mit der neuen Höhe aufgerufen (zum Merken). */
    public void setOnResized(DoubleConsumer action) {
        this.onResized = action;
    }

    public StringProperty textProperty() {
        return text;
    }

    public String getText() {
        return text.get();
    }

    public void setText(String value) {
        text.set(value == null ? "" : value);
    }

    public void setPromptText(String value) {
        prompt.setText(value);
    }

    public String getPromptText() {
        return prompt.getText();
    }

    /** Höhe in Zeilen wie bei {@code TextArea}. */
    public void setPrefRowCount(int rows) {
        setPrefHeight(rows * LINE_HEIGHT + 12);
        setMinHeight(2 * LINE_HEIGHT + 12);
    }

    public void setEditable(boolean editable) {
        area.setEditable(editable);
    }

    public boolean isEditable() {
        return area.isEditable();
    }

    public int getCaretPosition() {
        return area.getCaretPosition();
    }

    public void insertText(int position, String value) {
        area.insertText(position, value);
    }

    /** Text an der Cursorposition einfügen bzw. die Auswahl ersetzen. */
    public void replaceSelection(String value) {
        area.replaceSelection(value);
    }

    @Override
    public void requestFocus() {
        area.requestFocus();
    }

    /** Das eigentliche Eingabefeld (z. B. für Tastenkürzel). */
    CodeArea area() {
        return area;
    }
}
