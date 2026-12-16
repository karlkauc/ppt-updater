package com.pptupdater.ui;

import atlantafx.base.theme.Styles;
import com.pptupdater.core.run.BindingStatus;
import javafx.scene.control.Label;
import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

import static com.pptupdater.core.i18n.I18n.tr;

/** Einheitliche Darstellung der Status OK, Warnung, Fehler und Übersprungen. */
final class StatusLabels {

    private StatusLabels() {
    }

    static Label of(BindingStatus status) {
        Label label = new Label(text(status), icon(status));
        label.getStyleClass().addAll("status", styleClass(status));
        return label;
    }

    /** Anzeigetext des Status (wie {@link BindingStatus#label()}, aber übersetzt). */
    static String text(BindingStatus status) {
        return switch (status) {
            case OK -> tr("OK");
            case WARNING -> tr("Warnung");
            case ERROR -> tr("Fehler");
            case SKIPPED -> tr("Übersprungen");
        };
    }

    static FontIcon icon(BindingStatus status) {
        FontIcon icon = Icons.of(switch (status) {
            case OK -> Feather.CHECK_CIRCLE;
            case WARNING -> Feather.ALERT_TRIANGLE;
            case ERROR -> Feather.X_CIRCLE;
            case SKIPPED -> Feather.MINUS_CIRCLE;
        });
        icon.getStyleClass().add(styleClass(status));
        return icon;
    }

    static String styleClass(BindingStatus status) {
        return switch (status) {
            case OK -> Styles.SUCCESS;
            case WARNING -> Styles.WARNING;
            case ERROR -> Styles.DANGER;
            case SKIPPED -> "muted";
        };
    }

    /** Art eines Shapes aus dem Core ({@code TemplateShapes}, {@code SlidePreview}) in der Sprache der Oberfläche. */
    static String kind(String coreKind) {
        return com.pptupdater.core.pptx.ShapeIndex.kindLabel(coreKind);
    }
}
