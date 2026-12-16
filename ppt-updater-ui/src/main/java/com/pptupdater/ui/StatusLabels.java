package com.pptupdater.ui;

import atlantafx.base.theme.Styles;
import com.pptupdater.core.run.BindingStatus;
import javafx.scene.control.Label;
import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

import static com.pptupdater.core.i18n.I18n.tr;

/** Uniform display of the statuses OK, warning, error and skipped. */
final class StatusLabels {

    private StatusLabels() {
    }

    static Label of(BindingStatus status) {
        Label label = new Label(text(status), icon(status));
        label.getStyleClass().addAll("status", styleClass(status));
        return label;
    }

    /** Display text of the status (like {@link BindingStatus#label()}, but translated). */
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

    /** Kind of a shape from the core ({@code TemplateShapes}, {@code SlidePreview}) in the language of the user interface. */
    static String kind(String coreKind) {
        return com.pptupdater.core.pptx.ShapeIndex.kindLabel(coreKind);
    }
}
