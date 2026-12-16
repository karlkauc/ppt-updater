package com.pptupdater.ui;

import atlantafx.base.controls.Notification;
import atlantafx.base.theme.Styles;
import javafx.animation.FadeTransition;
import javafx.animation.PauseTransition;
import javafx.animation.SequentialTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import org.kordamp.ikonli.feather.Feather;

/**
 * Kurze Erfolgsmeldungen unten rechts (dort liegen keine Bedienelemente), die nach einigen Sekunden verschwinden. Fehler und Warnungen bleiben als
 * Banner auf der Seite stehen, damit sie nicht übersehen werden.
 */
final class Toasts {

    static final Duration VISIBLE = Duration.seconds(4);

    private final VBox stack = new VBox(8);
    private final StackPane layer = new StackPane(stack);

    Toasts() {
        stack.setAlignment(Pos.BOTTOM_RIGHT);
        stack.setPickOnBounds(false);
        stack.setMaxWidth(380);
        stack.setMaxHeight(VBox.USE_PREF_SIZE);
        StackPane.setAlignment(stack, Pos.BOTTOM_RIGHT);
        StackPane.setMargin(stack, new Insets(0, 20, 20, 0));
        layer.setPickOnBounds(false);
        layer.getStyleClass().add("toast-layer");
    }

    /** Ebene über dem Fenster; wird vom Fenster über den Inhalt gelegt. */
    StackPane layer() {
        return layer;
    }

    /** Erfolgsmeldung anzeigen. */
    void success(String message) {
        Notification toast = new Notification(message, Icons.of(Feather.CHECK_CIRCLE));
        toast.getStyleClass().addAll(Styles.SUCCESS, Styles.ELEVATED_2, "toast");
        toast.setPrefWidth(360);
        toast.setMaxWidth(360);
        toast.setOnClose(e -> stack.getChildren().remove(toast));
        stack.getChildren().add(toast);

        FadeTransition in = new FadeTransition(Duration.millis(150), toast);
        in.setFromValue(0);
        in.setToValue(1);
        FadeTransition out = new FadeTransition(Duration.millis(300), toast);
        out.setToValue(0);
        SequentialTransition show = new SequentialTransition(in, new PauseTransition(VISIBLE), out);
        show.setOnFinished(e -> stack.getChildren().remove(toast));
        show.play();
    }
}
